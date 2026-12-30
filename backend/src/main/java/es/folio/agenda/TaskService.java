package es.folio.agenda;

import es.folio.audit.Audit;
import es.folio.common.ApiException;
import es.folio.common.Dates;
import es.folio.common.Db;
import es.folio.common.Page;
import es.folio.security.Access;
import es.folio.security.Auth;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class TaskService {
    private final TaskRepository tasks;
    private final Db db;
    private final Access access;
    private final Audit audit;
    private final Notifications notifications;

    public record Input(@NotBlank(message = "Indique qué hay que hacer") @Size(max = 250) String title, String description, UUID caseId, UUID clientId, UUID assigneeId, List<UUID> collaboratorIds, @Pattern(regexp = "BAJA|MEDIA|ALTA|URGENTE") String priority,
                        @Pattern(regexp = "PENDIENTE|EN_CURSO|EN_REVISION|BLOQUEADA|COMPLETADA|CANCELADA") String status, LocalDate dueOn, List<UUID> documentIds, Integer version) {}
    public record Row(UUID id, String title, String description, UUID caseId, String caseReference, String caseTitle, UUID clientId, String clientName, UUID assigneeId, String assigneeName, String priority, String status, LocalDate dueOn, Instant completedAt, String origin, String createdByName, long comments, List<UUID> collaboratorIds, List<UUID> documentIds, int version, Instant createdAt) {}
    public record Comment(UUID id, String body, String author, Instant createdAt) {}

    private static final String COLS = "t.id, t.title, t.description, t.case_id, k.reference case_reference, k.title case_title, t.client_id, c.display_name client_name, t.assignee_id, u.full_name assignee_name, t.priority, t.status, t.due_on, t.completed_at, t.origin, cu.full_name created_by_name, "
            + "(select count(*) from task_comments x where x.task_id = t.id) as comments, array(select user_id from task_collaborators x where x.task_id = t.id) collaborator_ids, array(select document_id from task_documents x where x.task_id = t.id) document_ids, t.version, t.created_at";
    private static final String FROM = "tasks t left join cases k on k.id = t.case_id left join clients c on c.id = coalesce(t.client_id, k.client_id) left join users u on u.id = t.assignee_id left join users cu on cu.id = t.created_by";
    private static final Map<String, String> SORT = Map.of("title", "t.title", "dueOn", "t.due_on", "priority", "array_position(array['URGENTE','ALTA','MEDIA','BAJA'], t.priority)", "assigneeName", "u.full_name", "status", "array_position(array['PENDIENTE','EN_CURSO','EN_REVISION','BLOQUEADA','COMPLETADA','CANCELADA'], t.status)");

    /** Visible para asignado, colaboradores, autor y quien accede al expediente. */
    static String scope() {
        return "(t.assignee_id = :me or t.created_by = :me or exists (select 1 from task_collaborators tc where tc.task_id = t.id and tc.user_id = :me) or t.case_id is not null and k.deleted_at is null and " + Access.caseScope("k")
                + " or t.case_id is null and " + Auth.can("cases.read_all") + ")";
    }

    @Transactional(readOnly = true)
    public Page<Row> list(String q, UUID clientId, UUID caseId, UUID assignee, String status, String priority, String due, String sort, int page, int size) {
        boolean open = "ABIERTAS".equals(status);
        return db.query(COLS, FROM).where("t.deleted_at is null").where(scope(), "me", Access.me()).search("t.search", q).eq("(t.client_id = :cl or exists (select 1 from cases ck where ck.id = t.case_id and ck.client_id = :cl))", "cl", clientId).eq("t.case_id = :c", "c", caseId).eq("(t.assignee_id = :a or exists (select 1 from task_collaborators tc where tc.task_id = t.id and tc.user_id = :a))", "a", assignee)
                .when(open, "t.status not in ('COMPLETADA','CANCELADA')").eq("t.status = :s", "s", open ? null : status).eq("t.priority = :p", "p", priority)
                .when("VENCIDAS".equals(due), "t.due_on < current_date and t.status not in ('COMPLETADA','CANCELADA')").when("HOY".equals(due), "t.due_on = current_date").when("SEMANA".equals(due), "t.due_on between current_date and current_date + 7")
                .order(sort, SORT, "case when t.status in ('COMPLETADA','CANCELADA') then 1 else 0 end, t.due_on nulls last, array_position(array['URGENTE','ALTA','MEDIA','BAJA'], t.priority), t.id").page(Row.class, page, size);
    }

    @Transactional(readOnly = true)
    public Row get(UUID id) {
        return db.one(Row.class, "select " + COLS + " from " + FROM + " where t.id = :id and t.deleted_at is null and " + scope(), "id", id, "me", Access.me()).orElseThrow(() -> ApiException.notFound("Tarea"));
    }

    public List<Comment> comments(UUID id) {
        return db.list(Comment.class, "select x.id, x.body, u.full_name author, x.created_at from task_comments x left join users u on u.id = x.created_by where x.task_id = :id order by x.created_at", "id", id);
    }

    @Transactional
    public UUID create(Input in) {
        Auth.require("tasks.use");
        Task t = new Task();
        t.setOrigin(Auth.user().origin());
        apply(in, t);
        tasks.saveAndFlush(t);
        relations(t.getId(), in);
        audit.log("CREAR", "TAREA", t.getId(), "Tarea: " + t.getTitle());
        tell(t, in.collaboratorIds);
        return t.getId();
    }

    private void apply(Input in, Task t) {
        access.requireStaff(in.assigneeId, "assigneeId");
        if (in.caseId != null && !in.caseId.equals(t.getCaseId())) access.requireCase(in.caseId);
        if (in.clientId != null && !in.clientId.equals(t.getClientId())) access.requireClient(in.clientId);
        t.setTitle(in.title.trim());
        t.setDescription(in.description);
        t.setCaseId(in.caseId);
        t.setClientId(in.clientId);
        t.setAssigneeId(in.assigneeId);
        t.setPriority(in.priority == null ? "MEDIA" : in.priority);
        t.setDueOn(in.dueOn);
        status(t, in.status == null ? "PENDIENTE" : in.status);
    }

    private static void status(Task t, String s) {
        t.setStatus(s);
        if (!"COMPLETADA".equals(s)) t.setCompletedAt(null);
        else if (t.getCompletedAt() == null) t.setCompletedAt(Instant.now());
    }

    private void relations(UUID id, Input in) {
        if (in.collaboratorIds != null) {
            db.run("delete from task_collaborators where task_id = :t", "t", id);
            for (UUID u : in.collaboratorIds.stream().distinct().toList()) {
                access.requireStaff(u, "collaboratorIds");
                db.run("insert into task_collaborators (task_id, user_id) values (:t, :u)", "t", id, "u", u);
            }
        }
        if (in.documentIds != null) {
            db.run("delete from task_documents where task_id = :t", "t", id);
            for (UUID d : in.documentIds.stream().distinct().toList()) {
                access.requireDocument(d);
                db.run("insert into task_documents (task_id, document_id) values (:t, :d)", "t", id, "d", d);
            }
        }
    }

    private void tell(Task t, List<UUID> collaborators) {
        String body = t.getDueOn() == null ? null : "Vence el " + Dates.es(t.getDueOn());
        if (!Access.me().equals(t.getAssigneeId())) notifications.send(t.getAssigneeId(), "TAREA", "Nueva tarea: " + t.getTitle(), body, "/tareas?abrir=" + t.getId(), "tarea-" + t.getId());
        if (collaborators != null) collaborators.stream().filter(u -> !u.equals(Access.me())).forEach(u -> notifications.send(u, "TAREA", "Colabora en la tarea: " + t.getTitle(), body, "/tareas?abrir=" + t.getId(), "tarea-" + t.getId()));
    }

    @Transactional
    public void update(UUID id, Input in) {
        get(id);
        Task t = tasks.findById(id).orElseThrow(() -> ApiException.notFound("Tarea"));
        t.expectVersion(in.version);
        Map<String, Object> before = Audit.snapshot(t);
        apply(in, t);
        tasks.flush();
        relations(id, in);
        audit.log("MODIFICAR", "TAREA", id, "Tarea: " + t.getTitle(), Audit.diff(before, t));
        if (!java.util.Objects.equals(before.get("assigneeId"), t.getAssigneeId())) tell(t, null);
    }

    @Transactional
    public void changeStatus(UUID id, String s) {
        get(id);
        Task t = tasks.findById(id).orElseThrow(() -> ApiException.notFound("Tarea"));
        String from = t.getStatus();
        if (from.equals(s)) return;
        status(t, s);
        audit.log("CAMBIO_ESTADO", "TAREA", id, t.getTitle() + ": " + from.toLowerCase().replace('_', ' ') + " → " + s.toLowerCase().replace('_', ' '));
    }

    @Transactional
    public void comment(UUID id, String body) {
        Row t = get(id);
        db.run("insert into task_comments (task_id, body) values (:t, :b)", "t", id, "b", body.trim());
        java.util.Set<UUID> people = new java.util.HashSet<>(t.collaboratorIds);
        if (t.assigneeId != null) people.add(t.assigneeId);
        people.remove(Access.me());
        String key = "comentario-" + UUID.randomUUID();
        people.forEach(u -> notifications.send(u, "TAREA", Auth.user().fullName() + " ha comentado en «" + t.title + "»", body.length() > 140 ? body.substring(0, 140) + "…" : body, "/tareas?abrir=" + id, key));
    }

    @Transactional
    public void delete(UUID id) {
        get(id);
        Task t = tasks.findById(id).orElseThrow(() -> ApiException.notFound("Tarea"));
        if (!Auth.can("cases.read_all") && !Access.me().equals(t.getCreatedBy()) && !Access.me().equals(t.getAssigneeId())) throw ApiException.forbidden("Solo puede eliminarla quien la creó o la tiene asignada");
        t.softDelete();
        audit.log("ELIMINAR", "TAREA", id, t.getTitle() + " enviada a la papelera");
    }
}
