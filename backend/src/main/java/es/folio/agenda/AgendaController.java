package es.folio.agenda;

import es.folio.audit.Audit;
import es.folio.common.ApiException;
import es.folio.common.Db;
import es.folio.common.Page;
import es.folio.security.Access;
import es.folio.security.Can;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
class AgendaController {
    private final DeadlineService deadlines;
    private final TaskService tasks;
    private final AppointmentService appointments;
    private final Db db;
    private final Audit audit;

    // ---------- Plazos ----------
    record Reason(@NotBlank(message = "Indique el motivo") String reason) {}

    @GetMapping("/deadlines")
    @Can("deadlines.read")
    Page<DeadlineService.Row> list(@RequestParam(required = false) UUID caseId, @RequestParam(required = false) UUID responsibleId, @RequestParam(required = false) String status, @RequestParam(required = false) LocalDate from, @RequestParam(required = false) LocalDate to,
                                   @RequestParam(required = false) String q, @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "50") int size) {
        return deadlines.list(caseId, responsibleId, status, from, to, q, page, size);
    }

    @GetMapping("/deadlines/{id}")
    @Can("deadlines.read")
    DeadlineService.Row deadline(@PathVariable UUID id) {
        return deadlines.get(id);
    }

    @PostMapping("/deadlines/calculate")
    @Can("deadlines.read")
    DeadlineCalculator.Result calculate(@Valid @RequestBody DeadlineService.CalcRequest r) {
        return deadlines.calculate(r);
    }

    @PostMapping("/deadlines")
    @Can("deadlines.write")
    Map<String, UUID> create(@Valid @RequestBody DeadlineService.Input in) {
        return Map.of("id", deadlines.create(in));
    }

    @PutMapping("/deadlines/{id}")
    @Can("deadlines.write")
    void update(@PathVariable UUID id, @Valid @RequestBody DeadlineService.Input in) {
        deadlines.update(id, in);
    }

    @PostMapping("/deadlines/{id}/confirm")
    @Can("deadlines.confirm")
    void confirm(@PathVariable UUID id) {
        deadlines.confirm(id);
    }

    @PostMapping("/deadlines/{id}/complete")
    @Can("deadlines.write")
    void complete(@PathVariable UUID id) {
        deadlines.complete(id);
    }

    @PostMapping("/deadlines/{id}/cancel")
    @Can("deadlines.write")
    void cancel(@PathVariable UUID id, @Valid @RequestBody Reason r) {
        deadlines.cancel(id, r.reason);
    }

    @DeleteMapping("/deadlines/{id}")
    @Can("deadlines.write")
    void delete(@PathVariable UUID id) {
        deadlines.delete(id);
    }

    @GetMapping("/deadline-rules")
    @Can("deadlines.read")
    List<DeadlineService.RuleRow> rules(@RequestParam(defaultValue = "false") boolean all) {
        return deadlines.rules(all);
    }

    @GetMapping("/deadline-rules/{id}/provisions")
    @Can("deadlines.read")
    List<DeadlineService.Provision> provisions(@PathVariable UUID id) {
        return deadlines.provisions(id);
    }

    // ---------- Calendarios locales ----------
    record HolidayInput(@NotNull LocalDate day, @NotBlank String name) {}
    record CalendarInput(@NotBlank(message = "Indique el municipio") String name, @NotBlank(message = "Indique la fuente (boletín u ordenanza)") String source, @NotEmpty(message = "Añada al menos una fiesta") List<@Valid HolidayInput> days) {}

    @GetMapping("/calendars")
    @Can("deadlines.read")
    List<Map<String, Object>> calendars() {
        return db.maps("select c.id, c.scope, c.region_code, c.name, c.source, c.source_url, c.years, c.verified_on, c.org_id is not null as own, (select jsonb_agg(jsonb_build_object('day', h.day, 'name', h.name) order by h.day) from holidays h where h.calendar_id = c.id) as days from holiday_calendars c order by array_position(array['NACIONAL','AUTONOMICO','LOCAL'], c.scope), c.name");
    }

    @PostMapping("/calendars")
    @Can("settings.manage")
    @Transactional
    public Map<String, UUID> addCalendar(@Valid @RequestBody CalendarInput in) {
        List<Integer> years = in.days.stream().map(d -> d.day.getYear()).distinct().sorted().toList();
        UUID id = db.insert("insert into holiday_calendars (org_id, scope, name, source, years, verified_on) values (app_org(), 'LOCAL', :n, :s, :y::int[], current_date)", "n", in.name.trim(), "s", in.source.trim(), "y", Db.array(years));
        for (HolidayInput h : in.days) db.run("insert into holidays (org_id, calendar_id, day, name) values (app_org(), :c, :d, :n) on conflict do nothing", "c", id, "d", h.day, "n", h.name.trim());
        audit.log("CONFIGURACION", "CALENDARIO", id, "Calendario local añadido: " + in.name + ". Fuente: " + in.source);
        return Map.of("id", id);
    }

    @DeleteMapping("/calendars/{id}")
    @Can("settings.manage")
    @Transactional
    public void removeCalendar(@PathVariable UUID id) {
        if (db.count("select count(*) from deadlines where local_calendar_id = :id", "id", id) > 0) throw ApiException.conflict("Hay plazos calculados con este calendario");
        String name = db.one(String.class, "delete from holiday_calendars where id = :id and org_id = app_org() returning name", "id", id).orElseThrow(() -> ApiException.notFound("Calendario"));
        audit.log("CONFIGURACION", "CALENDARIO", id, "Calendario local eliminado: " + name);
    }

    // ---------- Agenda ----------
    @GetMapping("/agenda")
    @Can("calendar.use")
    List<AppointmentService.Item> agenda(@RequestParam LocalDate from, @RequestParam LocalDate to, @RequestParam(required = false) UUID userId, @RequestParam(required = false) UUID caseId) {
        return appointments.agenda(from, to, userId, caseId);
    }

    /** Exportación iCalendar para abrir en Outlook, Google Calendar o Apple. */
    @GetMapping("/agenda.ics")
    @Can("calendar.use")
    ResponseEntity<String> ics(@RequestParam LocalDate from, @RequestParam LocalDate to, @RequestParam(required = false) UUID userId, @RequestParam(required = false) UUID caseId) {
        DateTimeFormatter utc = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'").withZone(ZoneOffset.UTC);
        DateTimeFormatter day = DateTimeFormatter.BASIC_ISO_DATE;
        StringBuilder b = new StringBuilder("BEGIN:VCALENDAR\r\nVERSION:2.0\r\nPRODID:-//Folio//Agenda//ES\r\n");
        for (AppointmentService.Item i : appointments.agenda(from, to, userId, caseId)) {
            b.append("BEGIN:VEVENT\r\nUID:").append(i.id()).append("@folio\r\nDTSTAMP:").append(utc.format(Instant.now())).append("\r\n");
            if (i.startsAt() != null) b.append("DTSTART:").append(utc.format(i.startsAt())).append("\r\nDTEND:").append(utc.format(i.endsAt())).append("\r\n");
            else b.append("DTSTART;VALUE=DATE:").append(day.format(i.day())).append("\r\nDTEND;VALUE=DATE:").append(day.format(i.day().plusDays(1))).append("\r\n");
            b.append("SUMMARY:").append(ics((i.kind().equals("PLAZO") ? "Plazo: " : i.kind().equals("TAREA") ? "Tarea: " : "") + i.title() + (i.caseReference() == null ? "" : " (" + i.caseReference() + ")"))).append("\r\nEND:VEVENT\r\n");
        }
        return ResponseEntity.ok().header("Content-Type", "text/calendar; charset=UTF-8").header("Content-Disposition", "attachment; filename=\"agenda.ics\"").body(b.append("END:VCALENDAR\r\n").toString());
    }

    private static String ics(String s) {
        return s.replace("\\", "\\\\").replace(",", "\\,").replace(";", "\\;").replaceAll("\\R", "\\\\n");
    }

    @GetMapping("/appointments/{id}")
    @Can("calendar.use")
    AppointmentService.Row appointment(@PathVariable UUID id) {
        return appointments.get(id);
    }

    @PostMapping("/appointments")
    @Can("calendar.use")
    Map<String, UUID> createAppointment(@Valid @RequestBody AppointmentService.Input in) {
        return Map.of("id", appointments.create(in));
    }

    @PutMapping("/appointments/{id}")
    @Can("calendar.use")
    void updateAppointment(@PathVariable UUID id, @Valid @RequestBody AppointmentService.Input in) {
        appointments.update(id, in);
    }

    @DeleteMapping("/appointments/{id}")
    @Can("calendar.use")
    void deleteAppointment(@PathVariable UUID id) {
        appointments.delete(id);
    }

    // ---------- Tareas ----------
    record StatusInput(@NotNull @Pattern(regexp = "PENDIENTE|EN_CURSO|EN_REVISION|BLOQUEADA|COMPLETADA|CANCELADA") String status) {}
    record CommentInput(@NotBlank(message = "Escriba el comentario") @Size(max = 4000) String body) {}

    @GetMapping("/tasks")
    @Can("tasks.use")
    Page<TaskService.Row> tasks(@RequestParam(required = false) String q, @RequestParam(required = false) UUID clientId, @RequestParam(required = false) UUID caseId, @RequestParam(required = false) UUID assigneeId, @RequestParam(required = false) String status, @RequestParam(required = false) String priority,
                                @RequestParam(required = false) String due, @RequestParam(required = false) String sort, @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "50") int size) {
        return tasks.list(q, clientId, caseId, assigneeId, status, priority, due, sort, page, size);
    }

    @GetMapping("/tasks/{id}")
    @Can("tasks.use")
    Map<String, Object> task(@PathVariable UUID id) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("task", tasks.get(id));
        m.put("comments", tasks.comments(id));
        m.put("documents", db.maps("select d.id, d.name from task_documents x join documents d on d.id = x.document_id where x.task_id = :id and d.deleted_at is null and " + Access.documentScope("d"), "id", id, "me", Access.me()));
        m.put("history", db.maps("select at, user_name, action, summary, changes, origin from audit_log where entity_type = 'TAREA' and entity_id = :id order by at desc, id desc limit 50", "id", id));
        return m;
    }

    @PostMapping("/tasks")
    @Can("tasks.use")
    Map<String, UUID> createTask(@Valid @RequestBody TaskService.Input in) {
        return Map.of("id", tasks.create(in));
    }

    @PutMapping("/tasks/{id}")
    @Can("tasks.use")
    void updateTask(@PathVariable UUID id, @Valid @RequestBody TaskService.Input in) {
        tasks.update(id, in);
    }

    @PostMapping("/tasks/{id}/status")
    @Can("tasks.use")
    void taskStatus(@PathVariable UUID id, @Valid @RequestBody StatusInput s) {
        tasks.changeStatus(id, s.status);
    }

    @PostMapping("/tasks/{id}/comments")
    @Can("tasks.use")
    void taskComment(@PathVariable UUID id, @Valid @RequestBody CommentInput c) {
        tasks.comment(id, c.body);
    }

    @DeleteMapping("/tasks/{id}")
    @Can("tasks.use")
    void deleteTask(@PathVariable UUID id) {
        tasks.delete(id);
    }

    // ---------- Avisos ----------
    @GetMapping("/notifications")
    Map<String, Object> notifications() {
        return Map.of("unread", db.count("select count(*) from notifications where user_id = :me and read_at is null", "me", Access.me()),
                "items", db.maps("select id, type, title, body, link, read_at, created_at from notifications where user_id = :me order by created_at desc limit 40", "me", Access.me()));
    }

    @PostMapping("/notifications/read")
    @Transactional
    public void readAll(@RequestParam(required = false) UUID id) {
        db.run("update notifications set read_at = now() where user_id = :me and read_at is null and (:id::uuid is null or id = :id)", "me", Access.me(), "id", id);
    }
}
