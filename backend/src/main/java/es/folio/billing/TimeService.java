package es.folio.billing;

import es.folio.audit.Audit;
import es.folio.common.ApiException;
import es.folio.common.Db;
import es.folio.common.Page;
import es.folio.security.Access;
import es.folio.security.Auth;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.stereotype.Service;

/** Registro de horas. */
@Service
@RequiredArgsConstructor
public class TimeService {
    private final Db db;
    private final Access access;
    private final Audit audit;

    public record Input(@NotNull(message = "Elija el expediente") UUID caseId, UUID userId, @NotNull(message = "Indique la fecha") LocalDate workedOn, @Min(value = 1, message = "Mínimo un minuto") @Max(value = 1440, message = "Máximo 24 horas") int minutes, @NotBlank(message = "Indique la actividad") String activityType, String description, @DecimalMin(value = "0", message = "No puede ser negativa") BigDecimal rate, boolean billable) {}
    public record Row(UUID id, UUID caseId, String caseReference, String caseTitle, UUID userId, String userName, LocalDate workedOn, int minutes, String activityType, String description, BigDecimal rate, BigDecimal amount, boolean billable, UUID invoiceId, String invoiceNumber) {}

    private static final String TIME = "time_entries t join cases k on k.id = t.case_id join users u on u.id = t.user_id left join invoices i on i.id = t.invoice_id";
    private static final String TIME_COLS = "t.*, k.reference case_reference, k.title case_title, u.full_name user_name, coalesce(i.full_number, case when i.id is not null then 'Borrador' end) invoice_number";

    public Page<Row> list(UUID caseId, UUID userId, LocalDate from, LocalDate to, Boolean pending, int page, int size) {
        // Quien no gestiona economía ve solo sus propias horas.
        return db.query(TIME_COLS, TIME).where("t.deleted_at is null").where(Access.caseScope("k"), "me", Access.me()).when(!Auth.can("billing.read"), "t.user_id = :me").eq("t.case_id = :c", "c", caseId).eq("t.user_id = :u", "u", userId).eq("t.worked_on >= :f", "f", from).eq("t.worked_on <= :to", "to", to)
                .when(Boolean.TRUE.equals(pending), "t.billable and t.invoice_id is null").order(null, Map.of(), "t.worked_on desc, t.created_at desc").page(Row.class, page, size);
    }

    @Transactional
    public UUID add(Input in) {
        Auth.require("time.write");
        UUID id = db.insert("insert into time_entries (case_id, user_id, worked_on, minutes, activity_type, description, rate, amount, billable) values (:c, :u, :d, :m, :a, :de, :r, :am, :b)", params(in));
        audit.log("CREAR", "HORAS", id, "Registro de " + in.minutes + " minutos: " + in.activityType);
        return id;
    }

    private Object[] params(Input in) {
        access.requireCase(in.caseId);
        UUID user = in.userId == null ? Access.me() : in.userId;
        if (!user.equals(Access.me()) && !Auth.can("cases.read_all")) throw ApiException.forbidden("Solo puede registrar sus propias horas");
        access.requireStaff(user, "userId");
        if (in.workedOn.isAfter(LocalDate.now())) throw ApiException.field("workedOn", "La fecha no puede ser futura");
        BigDecimal personal = db.list(BigDecimal.class, "select coalesce(hourly_rate, 0) from memberships where user_id = :u", "u", user).stream().findFirst().orElse(BigDecimal.ZERO);
        BigDecimal rate = in.rate != null && Auth.can("billing.read") ? in.rate : personal;
        BigDecimal amount = in.billable ? rate.multiply(BigDecimal.valueOf(in.minutes)).divide(BigDecimal.valueOf(60), 2, RoundingMode.HALF_UP) : BigDecimal.ZERO;
        return new Object[] {"c", in.caseId, "u", user, "d", in.workedOn, "m", in.minutes, "a", in.activityType.trim(), "de", in.description, "r", rate, "am", amount, "b", in.billable};
    }

    private Row own(UUID id) {
        Row t = db.one(Row.class, "select " + TIME_COLS + " from " + TIME + " where t.id = :id and t.deleted_at is null and " + Access.caseScope("k"), "id", id, "me", Access.me()).orElseThrow(() -> ApiException.notFound("Registro"));
        if (!t.userId.equals(Access.me()) && !Auth.can("cases.read_all")) throw ApiException.forbidden("Solo puede cambiar sus propias horas");
        if (t.invoiceId != null) throw ApiException.conflict("Estas horas ya están en una factura");
        return t;
    }

    @Transactional
    public void edit(UUID id, Input in) {
        own(id);
        Object[] p = java.util.Arrays.copyOf(params(in), 20);
        p[18] = "id";
        p[19] = id;
        db.run("update time_entries set case_id = :c, user_id = :u, worked_on = :d, minutes = :m, activity_type = :a, description = :de, rate = :r, amount = :am, billable = :b where id = :id", p);
        audit.log("MODIFICAR", "HORAS", id, "Registro de horas: " + in.activityType);
    }

    @Transactional
    public void delete(UUID id) {
        own(id);
        db.run("update time_entries set deleted_at = now(), deleted_by = :me where id = :id", "me", Access.me(), "id", id);
        audit.log("ELIMINAR", "HORAS", id, "Registro de horas enviado a la papelera");
    }
}
