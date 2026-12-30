package es.folio.agenda;

import es.folio.ai.LegalReader;
import es.folio.audit.Audit;
import es.folio.automation.DomainEvent;
import es.folio.cases.CaseService;
import es.folio.common.ApiException;
import es.folio.common.Db;
import es.folio.common.Json;
import es.folio.documents.DocumentProcessor;
import es.folio.documents.DocumentService;
import es.folio.documents.FileTypes;
import es.folio.security.Access;
import es.folio.security.Auth;
import es.folio.security.Can;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.zip.ZipInputStream;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import tools.jackson.databind.JsonNode;

/**
 * Notificaciones judiciales descargadas de LexNET (ZIP o PDF). No hay conexión con la Administración de
 * Justicia: se importan archivos que ya tiene el despacho, se proponen datos y una persona los confirma.
 */
@RestController
@RequestMapping("/api/notices")
@RequiredArgsConstructor
public class NoticeController {
    private final Db db;
    private final Access access;
    private final Audit audit;
    private final DocumentService documents;
    private final DocumentProcessor processor;
    private final CaseService cases;
    private final DeadlineService deadlines;
    private final TaskService tasks;
    private final CourtNoticeSource source;
    private final ApplicationEventPublisher events;
    private final TransactionTemplate tx;

    record Notice(UUID id, UUID batchId, UUID documentId, String documentName, String status, LocalDate receivedOn, JsonNode extraction, UUID suggestedCaseId, String suggestedCaseReference, String suggestedCaseTitle, UUID caseId, String caseReference, String reviewedByName, Instant reviewedAt, Instant createdAt) {}
    record ActivityPart(boolean create, String title, String description) {}
    record Confirm(@NotNull(message = "Elija el expediente") UUID caseId, @NotNull(message = "Indique la fecha de recepción") LocalDate receivedOn, @NotBlank(message = "Indique el nombre del documento") String documentName, ActivityPart activity, List<DeadlineService.@Valid Input> deadlines, List<TaskService.@Valid Input> tasks) {}
    record Candidate(UUID id, String reference, String title) {}

    private static final String SELECT = """
            select n.id, n.batch_id, n.document_id, d.name document_name, n.status, n.received_on, n.extraction, n.suggested_case_id, s.reference suggested_case_reference, s.title suggested_case_title, n.case_id, k.reference case_reference, u.full_name reviewed_by_name, n.reviewed_at, n.created_at
            from court_notices n join documents d on d.id = n.document_id left join cases s on s.id = n.suggested_case_id left join cases k on k.id = n.case_id left join users u on u.id = n.reviewed_by where """;

    /** Sin revisar: quien importó y quien accede a todo. Revisada: quien accede al expediente. */
    private static String scope() {
        return " (n.created_by = :me or " + Auth.can("cases.read_all") + " or n.case_id is not null and " + Access.caseScope("k") + ") ";
    }

    @GetMapping
    @Can("deadlines.read")
    List<Notice> list(@RequestParam(required = false) String status) {
        return db.list(Notice.class, SELECT + scope() + " and (:s::text is null or n.status = :s) order by n.created_at desc limit 200", "me", Access.me(), "s", status == null || status.isBlank() ? null : status);
    }

    @GetMapping("/{id}")
    @Can("deadlines.read")
    Notice get(@PathVariable UUID id) {
        return db.one(Notice.class, SELECT + scope() + " and n.id = :id", "me", Access.me(), "id", id).orElseThrow(() -> ApiException.notFound("Notificación"));
    }

    @PostMapping(value = "/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Can("deadlines.write")
    Map<String, Object> importFiles(@RequestPart("files") List<MultipartFile> files, @RequestParam(required = false) LocalDate receivedOn) throws IOException {
        List<CourtNoticeSource.Item> items = new ArrayList<>();
        for (MultipartFile f : files) items.addAll(source.read(f.getOriginalFilename(), f.getBytes()));
        if (items.isEmpty()) throw ApiException.field("files", "No se han encontrado documentos PDF");
        UUID batch = UUID.randomUUID();
        LocalDate day = receivedOn == null ? LocalDate.now() : receivedOn;
        List<UUID> ids = new ArrayList<>();
        List<Map<String, String>> rejected = new ArrayList<>();
        for (CourtNoticeSource.Item i : items) {
            try {
                ids.add(importOne(batch, i, day));
            } catch (ApiException e) {
                rejected.add(Map.of("file", i.name(), "reason", e.getMessage()));
            }
        }
        return Map.of("batchId", batch, "ids", ids, "rejected", rejected);
    }

    /** Una sola notificación, con el mismo tratamiento que si se subiera desde la pantalla. */
    public UUID importOne(String name, byte[] content, LocalDate day) {
        return importOne(UUID.randomUUID(), new CourtNoticeSource.Item(name, content), day);
    }

    private UUID importOne(UUID batch, CourtNoticeSource.Item item, LocalDate day) {
        UUID doc = tx.execute(s -> documents.store(new DocumentService.Meta(item.name(), "NOTIFICACION", List.of("LexNET"), "INTERNO", null, null, null, null), null, item.name(), item.content(), "NOTIFICACION"));
        // El texto hace falta ya para proponer datos: se extrae aquí en vez de esperar a la cola.
        UUID version = db.one(UUID.class, "select id from document_versions where document_id = :d", "d", doc).orElseThrow();
        processor.process(Auth.user().orgId(), version);
        List<DocumentService.PageText> text = waitForText(doc, version);
        LegalReader.Reading reading = LegalReader.read(text);
        return tx.execute(s -> {
            UUID suggested = suggest(reading).map(Candidate::id).orElse(null);
            UUID id = db.insert("insert into court_notices (batch_id, document_id, received_on, extraction, suggested_case_id) values (:b, :d, :r, :x::jsonb, :s)", "b", batch, "d", doc, "r", day, "x", Json.write(reading), "s", suggested);
            audit.log("IMPORTAR", "NOTIFICACION", id, "Notificación importada: " + item.name());
            events.publishEvent(new DomainEvent("NOTIFICACION_IMPORTADA", id, new LinkedHashMap<>(Map.of("name", item.name(), "userId", Access.me()))));
            return id;
        });
    }

    /** La cola en segundo plano puede haberse adelantado: se espera a que termine. */
    private List<DocumentService.PageText> waitForText(UUID doc, UUID version) {
        for (int i = 0; i < 300; i++) {
            String st = db.one(String.class, "select text_status from document_versions where id = :v", "v", version).orElseThrow();
            if (!st.equals("PENDIENTE") && !st.equals("PROCESANDO")) break;
            try {
                Thread.sleep(200);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        return documents.text(doc);
    }

    /** Coincidencia por NIG o número de procedimiento, y solo entre expedientes accesibles. */
    private java.util.Optional<Candidate> suggest(LegalReader.Reading r) {
        String nig = value(r, "nig").replaceAll("\\D", "");
        String number = value(r, "procedimiento");
        List<Candidate> c = nig.isEmpty() ? List.of() : db.list(Candidate.class, "select c.id, c.reference, c.title from cases c where c.deleted_at is null and regexp_replace(c.nig, '\\D', '', 'g') = :n and " + Access.caseScope("c"), "n", nig, "me", Access.me());
        if (c.isEmpty() && !number.isEmpty()) c = db.list(Candidate.class, "select c.id, c.reference, c.title from cases c where c.deleted_at is null and c.court_number like '%' || :n || '%' and " + Access.caseScope("c"), "n", number, "me", Access.me());
        return c.size() == 1 ? java.util.Optional.of(c.getFirst()) : java.util.Optional.empty();
    }

    private static String value(LegalReader.Reading r, String field) {
        return r.findings().stream().filter(f -> f.field().equals(field)).map(LegalReader.Finding::value).findFirst().orElse("");
    }

    /** Todo o nada: vincula, archiva, anota y crea lo que la persona haya confirmado. */
    @PostMapping("/{id}/confirm")
    @Can("deadlines.write")
    @Transactional
    public Map<String, Object> confirm(@PathVariable UUID id, @Valid @RequestBody Confirm c) {
        Notice n = get(id);
        if (!"PENDIENTE".equals(n.status)) throw ApiException.conflict("Esta notificación ya está revisada");
        access.requireCaseContent(c.caseId);
        db.run("update documents set case_id = :c, client_id = (select client_id from cases where id = :c), name = :n, version = version + 1, updated_at = now() where id = :d", "c", c.caseId, "n", c.documentName.trim(), "d", n.documentId);
        db.run("update court_notices set status = 'CONFIRMADA', case_id = :c, received_on = :r, reviewed_by = :me, reviewed_at = now() where id = :id", "c", c.caseId, "r", c.receivedOn, "me", Access.me(), "id", id);
        Map<String, Object> out = new LinkedHashMap<>();
        if (c.activity != null && c.activity.create) {
            out.put("activityId", cases.addActivity(c.caseId, new CaseService.ActivityInput("NOTIFICACION", c.receivedOn.atTime(12, 0).atZone(java.time.ZoneId.systemDefault()).toInstant(), c.activity.title == null || c.activity.title.isBlank() ? c.documentName : c.activity.title, c.activity.description, "INTERNA", List.of(n.documentId), "notificacion-" + id)));
        }
        List<UUID> created = new ArrayList<>();
        if (c.deadlines != null) for (DeadlineService.Input d : c.deadlines) created.add(deadlines.create(new DeadlineService.Input(c.caseId, d.title(), d.calculation(), d.dueOn(), d.court(), d.responsibleId(), d.notes(), n.documentId, "NOTIFICACION", null)));
        out.put("deadlineIds", created);
        List<UUID> made = new ArrayList<>();
        if (c.tasks != null) for (TaskService.Input t : c.tasks) made.add(tasks.create(new TaskService.Input(t.title(), t.description(), c.caseId, null, t.assigneeId(), t.collaboratorIds(), t.priority(), null, t.dueOn(), List.of(n.documentId), null)));
        out.put("taskIds", made);
        audit.log("CONFIRMAR", "NOTIFICACION", id, "Notificación archivada en el expediente: " + c.documentName);
        return out;
    }

    @PostMapping("/{id}/discard")
    @Can("deadlines.write")
    @Transactional
    public void discard(@PathVariable UUID id) {
        Notice n = get(id);
        if (!"PENDIENTE".equals(n.status)) throw ApiException.conflict("Esta notificación ya está revisada");
        db.run("update court_notices set status = 'DESCARTADA', reviewed_by = :me, reviewed_at = now() where id = :id", "me", Access.me(), "id", id);
        db.run("update documents set status = 'ARCHIVADO' where id = :d", "d", n.documentId);
        audit.log("DESCARTAR", "NOTIFICACION", id, "Notificación descartada: " + n.documentName);
    }

    /** Punto de extensión para un canal autorizado (LexNET corporativo). Hoy solo existe la importación manual. */
    interface CourtNoticeSource {
        record Item(String name, byte[] content) {}

        List<Item> read(String fileName, byte[] content) throws IOException;
    }

    @Component
    static class FileNoticeSource implements CourtNoticeSource {
        private static final int MAX_FILES = 100;
        private static final long MAX_TOTAL = 300L * 1024 * 1024;

        @Override
        public List<Item> read(String fileName, byte[] content) throws IOException {
            String ext = FileTypes.extension(fileName);
            if (ext.equals("pdf")) return List.of(new Item(FileTypes.safeName(fileName), content));
            if (!ext.equals("zip")) throw ApiException.field("files", "Use archivos PDF o ZIP");
            List<Item> out = new ArrayList<>();
            long total = 0;
            try (ZipInputStream z = new ZipInputStream(new ByteArrayInputStream(content))) {
                for (var e = z.getNextEntry(); e != null; e = z.getNextEntry()) {
                    if (e.isDirectory() || !FileTypes.extension(e.getName()).equals("pdf")) continue;
                    // Límites reales de lectura: el tamaño declarado en el ZIP no es fiable.
                    ByteArrayOutputStream b = new ByteArrayOutputStream();
                    byte[] buf = new byte[16384];
                    for (int n = z.read(buf); n > 0; n = z.read(buf)) {
                        total += n;
                        if (total > MAX_TOTAL) throw ApiException.field("files", "El ZIP descomprimido supera el tamaño permitido");
                        b.write(buf, 0, n);
                    }
                    out.add(new Item(FileTypes.safeName(e.getName()), b.toByteArray()));
                    if (out.size() > MAX_FILES) throw ApiException.field("files", "El ZIP contiene más de " + MAX_FILES + " documentos");
                }
            }
            return out;
        }
    }
}
