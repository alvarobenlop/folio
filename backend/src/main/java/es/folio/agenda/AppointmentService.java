package es.folio.agenda;

import es.folio.audit.Audit;
import es.folio.common.ApiException;
import es.folio.common.Db;
import es.folio.security.Access;
import es.folio.security.Auth;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.stereotype.Service;

/** Citas y vista única de agenda. */
@Service
@RequiredArgsConstructor
public class AppointmentService {
    private final AppointmentRepository appointments;
    private final Db db;
    private final Access access;
    private final Audit audit;
    private final Notifications notifications;

    public record Input(@NotBlank(message = "Indique el título") @Size(max = 250) String title, @NotNull(message = "Elija el tipo") @Pattern(regexp = "SENALAMIENTO|VISTA|REUNION|LLAMADA|PRESENTACION|OTRO") String type, @NotNull(message = "Indique el inicio") Instant startsAt, Instant endsAt,
                            String location, UUID caseId, UUID clientId, UUID userId, String notes, boolean visibleToClient, @Pattern(regexp = "PROGRAMADA|REALIZADA|CANCELADA") String status, Integer version) {}
    public record Row(UUID id, String title, String type, Instant startsAt, Instant endsAt, String location, UUID caseId, String caseReference, UUID clientId, String clientName, UUID userId, String userName, String color, String notes, boolean visibleToClient, String status, int version) {}
    public record Item(String kind, UUID id, String title, Instant startsAt, Instant endsAt, LocalDate day, String type, String status, String detail, UUID caseId, String caseReference, UUID userId, String userName, String color) {}

    private static final String APPOINTMENTS = "select a.*, k.reference case_reference, c.display_name client_name, u.full_name user_name, m.color from appointments a left join cases k on k.id = a.case_id left join clients c on c.id = a.client_id join users u on u.id = a.user_id left join memberships m on m.user_id = a.user_id where a.deleted_at is null and ";

    private static String appointmentScope() {
        return "(a.user_id = :me or a.created_by = :me or " + Access.optionalCaseScope("a", "user_id") + ")";
    }

    /** Citas, plazos y tareas con fecha en un único calendario. Cada parte acota ya sus fechas para usar el índice; el filtro final fija el día exacto en hora peninsular. */
    public List<Item> agenda(LocalDate from, LocalDate to, UUID userId, UUID caseId) {
        if (to.isBefore(from) || to.isAfter(from.plusDays(100))) throw ApiException.invalid("Elija un intervalo de hasta 100 días");
        return db.list(Item.class, """
                select * from (
                  select 'CITA' kind, a.id, a.title, a.starts_at, a.ends_at, (a.starts_at at time zone 'Europe/Madrid')::date as day, a.type, a.status, a.location detail, a.case_id, k.reference case_reference, a.user_id, u.full_name user_name, m.color
                  from appointments a left join cases k on k.id = a.case_id join users u on u.id = a.user_id left join memberships m on m.user_id = a.user_id where a.deleted_at is null and a.status <> 'CANCELADA' and a.starts_at >= (cast(:from as date) - 1)::timestamptz and a.starts_at < (cast(:to as date) + 2)::timestamptz and %s
                  union all
                  select 'PLAZO', d.id, d.title, null, null, d.due_on, null, d.status, c.display_name, d.case_id, k.reference, d.responsible_id, u.full_name, m.color
                  from deadlines d join cases k on k.id = d.case_id join clients c on c.id = k.client_id join users u on u.id = d.responsible_id left join memberships m on m.user_id = d.responsible_id where :deadlines and d.deleted_at is null and k.deleted_at is null and d.status <> 'CANCELADO' and d.due_on between :from and :to and %s
                  union all
                  select 'TAREA', t.id, t.title, null, null, t.due_on, t.priority, t.status, null, t.case_id, k.reference, t.assignee_id, u.full_name, m.color
                  from tasks t left join cases k on k.id = t.case_id left join users u on u.id = t.assignee_id left join memberships m on m.user_id = t.assignee_id where t.deleted_at is null and t.due_on between :from and :to and t.status not in ('COMPLETADA','CANCELADA') and %s
                ) x where day between :from and :to and (:user::uuid is null or user_id = :user) and (:case::uuid is null or case_id = :case) order by day, starts_at nulls first, title limit 2000""".formatted(appointmentScope(), Access.caseScope("k"), TaskService.scope()),
                "me", Access.me(), "from", from, "to", to, "user", userId, "case", caseId, "deadlines", Auth.can("deadlines.read"));
    }

    public Row get(UUID id) {
        return db.one(Row.class, APPOINTMENTS + "a.id = :id and " + appointmentScope(), "id", id, "me", Access.me()).orElseThrow(() -> ApiException.notFound("Cita"));
    }

    @Transactional
    public UUID create(Input in) {
        Auth.require("calendar.use");
        Appointment a = new Appointment();
        apply(in, a);
        appointments.saveAndFlush(a);
        audit.log("CREAR", "CITA", a.getId(), a.getTitle());
        if (!Access.me().equals(a.getUserId())) notifications.send(a.getUserId(), "CITA", "Nueva cita: " + a.getTitle(), null, "/agenda", "cita-" + a.getId());
        return a.getId();
    }

    @Transactional
    public void update(UUID id, Input in) {
        get(id);
        Appointment a = appointments.findById(id).orElseThrow();
        a.expectVersion(in.version);
        Map<String, Object> before = Audit.snapshot(a);
        apply(in, a);
        audit.log("MODIFICAR", "CITA", id, a.getTitle(), Audit.diff(before, a));
    }

    private void apply(Input in, Appointment a) {
        UUID user = in.userId == null ? Access.me() : in.userId;
        access.requireStaff(user, "userId");
        Instant end = in.endsAt == null ? in.startsAt.plus(Duration.ofHours(1)) : in.endsAt;
        if (end.isBefore(in.startsAt)) throw ApiException.field("endsAt", "El final es anterior al inicio");
        UUID client = in.clientId;
        if (in.caseId != null) {
            if (!in.caseId.equals(a.getCaseId())) access.requireCase(in.caseId);
            client = db.one(UUID.class, "select client_id from cases where id = :c", "c", in.caseId).orElseThrow();
        } else if (client != null && !client.equals(a.getClientId())) access.requireClient(client);
        if (in.visibleToClient && client == null) throw ApiException.field("visibleToClient", "Elija el cliente o expediente para mostrarle la cita");
        a.setTitle(in.title.trim());
        a.setType(in.type);
        a.setStartsAt(in.startsAt);
        a.setEndsAt(end);
        a.setLocation(in.location);
        a.setCaseId(in.caseId);
        a.setClientId(client);
        a.setUserId(user);
        a.setNotes(in.notes);
        a.setVisibleToClient(in.visibleToClient);
        a.setStatus(in.status == null ? "PROGRAMADA" : in.status);
    }

    @Transactional
    public void delete(UUID id) {
        get(id);
        Appointment a = appointments.findById(id).orElseThrow();
        a.softDelete();
        audit.log("ELIMINAR", "CITA", id, a.getTitle() + " enviada a la papelera");
    }
}
