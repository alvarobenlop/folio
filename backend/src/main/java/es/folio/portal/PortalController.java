package es.folio.portal;

import es.folio.agenda.Notifications;
import es.folio.billing.BillingService;
import es.folio.billing.EngagementService;
import es.folio.comms.CommsService;
import es.folio.common.ApiException;
import es.folio.common.Db;
import es.folio.documents.DocumentService;
import es.folio.documents.Exporter;
import es.folio.security.Access;
import es.folio.security.Auth;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * Portal del cliente. Cada consulta filtra por el cliente de la sesión y enumera las columnas que puede ver:
 * nunca notas, actuaciones internas, plazos, tareas, horas ni documentos no compartidos.
 */
@RestController
@RequestMapping("/api/portal")
@RequiredArgsConstructor
class PortalController {
    private final Db db;
    private final DocumentService documents;
    private final BillingService billing;
    private final EngagementService letters;
    private final CommsService comms;
    private final Notifications notifications;
    private final org.springframework.context.ApplicationEventPublisher events;

    record Decision(boolean accept, @NotBlank(message = "Escriba su nombre completo") @Size(min = 3, max = 150) String name) {}
    record MessageIn(UUID threadId, UUID caseId, @Size(max = 200) String subject, @NotBlank(message = "Escriba el mensaje") @Size(max = 8000) String body) {}
    record LinkIn(boolean inline) {}

    private static final String CASES = "select k.id, k.reference, k.title, a.name area_name, a.color area_color, k.court, k.court_number, k.opened_on, k.closed_on, coalesce(nullif(k.portal_status, ''), case s.category when 'CERRADO' then 'Cerrado' when 'PREVIO' then 'En estudio' else 'En curso' end) status, u.full_name lawyer_name from cases k join practice_areas a on a.id = k.area_id join case_statuses s on s.id = k.status_id join users u on u.id = k.responsible_id where k.client_id = :c and k.portal_visible and k.deleted_at is null";
    private static final String DOCS = "select d.id, d.name, d.category, d.case_id, k.reference case_reference, d.source, coalesce(d.shared_at, d.created_at) shared_at, v.mime, v.size_bytes from documents d join document_versions v on v.document_id = d.id and v.version_no = d.current_version left join cases k on k.id = d.case_id where d.client_id = :c and d.visibility = 'COMPARTIDO' and d.deleted_at is null and d.status = 'ACTIVO' and (d.case_id is null or (k.portal_visible and k.deleted_at is null))";

    private static UUID client() {
        UUID c = Auth.user().clientId();
        if (c == null) throw ApiException.forbidden("Área reservada a clientes");
        return c;
    }

    @GetMapping("/home")
    Map<String, Object> home() {
        UUID c = client();
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("client", db.one(String.class, "select display_name from clients where id = :c", "c", c).orElse(""));
        m.put("firm", db.maps("select name, phone, email, address, postal_code, city from organizations where id = :o", "o", Auth.user().orgId()).getFirst());
        m.put("cases", db.maps(CASES + " order by k.closed_on nulls first, k.opened_on desc", "c", c));
        m.put("appointments", db.maps("select a.id, a.title, a.type, a.starts_at, a.ends_at, a.location, k.reference case_reference from appointments a left join cases k on k.id = a.case_id where a.deleted_at is null and a.visible_to_client and a.status = 'PROGRAMADA' and a.starts_at > now() - interval '1 hour' and (a.client_id = :c or (k.client_id = :c and k.portal_visible)) order by a.starts_at limit 10", "c", c));
        m.put("news", news(c, null, 8));
        m.put("documents", db.maps(DOCS + " order by shared_at desc limit 5", "c", c));
        m.put("pendingBudgets", db.count("select count(*) from budgets where client_id = :c and status = 'ENVIADO' and deleted_at is null", "c", c));
        m.put("pendingLetters", db.count("select count(*) from engagement_letters where client_id = :c and status = 'PENDIENTE_FIRMA'", "c", c));
        m.put("unpaidInvoices", db.count("select count(*) from invoices where client_id = :c and status in ('EMITIDA','PARCIAL')", "c", c));
        return m;
    }

    private List<Map<String, Object>> news(UUID client, UUID kase, int limit) {
        return db.maps("select x.id, x.type, x.occurred_at, x.title, x.description, k.id case_id, k.reference case_reference from case_activities x join cases k on k.id = x.case_id where x.visibility = 'CLIENTE' and x.deleted_at is null and k.client_id = :c and k.portal_visible and k.deleted_at is null and (:k::uuid is null or k.id = :k) order by x.occurred_at desc limit :l", "c", client, "k", kase, "l", limit);
    }

    @GetMapping("/cases/{id}")
    Map<String, Object> kase(@PathVariable UUID id) {
        UUID c = client();
        Map<String, Object> k = db.maps(CASES + " and k.id = :id", "c", c, "id", id).stream().findFirst().orElseThrow(() -> ApiException.notFound("Expediente"));
        return Map.of("case", k, "news", news(c, id, 100), "documents", db.maps(DOCS + " and d.case_id = :id order by shared_at desc", "c", c, "id", id));
    }

    // ---------- Documentos ----------
    @GetMapping("/documents")
    List<Map<String, Object>> docs() {
        return db.maps(DOCS + " order by shared_at desc limit 300", "c", client());
    }

    @PostMapping("/documents/{id}/link")
    Map<String, String> link(@PathVariable UUID id, @RequestBody LinkIn in) {
        client();
        return Map.of("url", documents.link(id, null, in.inline));
    }

    @PostMapping(value = "/documents", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Transactional
    Map<String, UUID> upload(@RequestPart("file") MultipartFile file, @RequestParam(required = false) UUID caseId) throws IOException {
        UUID c = client();
        if (caseId != null) kase(caseId);
        UUID id = documents.store(new DocumentService.Meta(null, "DOC_CLIENTE", List.of(), "COMPARTIDO", c, caseId, null, null), c, file.getOriginalFilename(), file.getBytes(), "PORTAL");
        UUID to = db.maps("select coalesce((select responsible_id from cases where id = :k), (select responsible_id from clients where id = :c)) u", "k", caseId, "c", c).stream().map(m -> (UUID) m.get("u")).filter(java.util.Objects::nonNull).findFirst().orElse(null);
        notifications.send(to, "DOCUMENTO", Auth.user().fullName() + " ha enviado un documento", file.getOriginalFilename(), "/documentos?abrir=" + id, "portal-doc-" + id);
        Map<String, Object> data = new LinkedHashMap<>(Map.of("clientId", c, "name", String.valueOf(file.getOriginalFilename())));
        if (caseId != null) data.put("caseId", caseId);
        if (to != null) data.put("responsibleId", to);
        events.publishEvent(new es.folio.automation.DomainEvent("DOCUMENTO_RECIBIDO", id, data));
        return Map.of("id", id);
    }

    // ---------- Presupuestos, encargos y facturas ----------
    @GetMapping("/economy")
    Map<String, Object> economy() {
        UUID c = client();
        return Map.of("budgets", db.maps("select id, number, title, issue_date, valid_until, status, total, valid_until < current_date expired from budgets where client_id = :c and status <> 'BORRADOR' and deleted_at is null order by issue_date desc", "c", c),
                "letters", db.maps("select id, title, body, status, signer_name, signed_at from engagement_letters where client_id = :c and status <> 'BORRADOR' order by created_at desc", "c", c),
                "invoices", db.maps("select id, full_number, issue_date, due_date, status, total, total - paid_amount pending, type from invoices where client_id = :c and status <> 'BORRADOR' order by issue_date desc", "c", c));
    }

    @PostMapping("/budgets/{id}/decision")
    void decide(@PathVariable UUID id, @Valid @RequestBody Decision d) {
        billing.decideBudget(id, d.accept, d.name.trim(), client());
    }

    @GetMapping("/budgets/{id}/pdf")
    ResponseEntity<byte[]> budget(@PathVariable UUID id) {
        BillingService.Budget b = billing.clientBudget(id, client());
        return Exporter.response(billing.budgetDocument(b), "pdf", "Presupuesto " + b.number());
    }

    @GetMapping("/invoices/{id}/pdf")
    ResponseEntity<byte[]> invoice(@PathVariable UUID id) {
        BillingService.Invoice i = billing.clientInvoice(id, client());
        return Exporter.response(billing.invoiceDocument(i), "pdf", "Factura " + i.fullNumber());
    }

    @PostMapping("/letters/{id}/sign")
    void sign(@PathVariable UUID id, @Valid @RequestBody Decision d) {
        client();
        letters.sign(id, d.name.trim(), d.accept);
    }

    // ---------- Mensajes y avisos ----------
    @GetMapping("/threads")
    List<Map<String, Object>> threads() {
        return comms.clientThreads(client()).stream().map(t -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", t.id());
            m.put("subject", t.subject());
            m.put("caseReference", t.caseReference());
            m.put("lastBody", t.lastBody());
            m.put("lastMessageAt", t.lastMessageAt());
            return m;
        }).toList();
    }

    @GetMapping("/threads/{id}")
    List<Map<String, Object>> thread(@PathVariable UUID id) {
        return comms.clientMessages(id, client());
    }

    @PostMapping("/messages")
    Map<String, UUID> message(@Valid @RequestBody MessageIn in) {
        client();
        if (in.threadId == null && (in.subject == null || in.subject.isBlank())) throw ApiException.field("subject", "Indique el asunto");
        return Map.of("id", comms.fromClient(in.threadId, in.caseId, in.subject, in.body));
    }

    @GetMapping("/notifications")
    Map<String, Object> notices() {
        client();
        return Map.of("unread", db.count("select count(*) from notifications where user_id = :me and read_at is null", "me", Access.me()), "items", db.maps("select id, type, title, link, read_at, created_at from notifications where user_id = :me order by created_at desc limit 40", "me", Access.me()));
    }

    @PostMapping("/notifications/read")
    void read() {
        client();
        db.run("update notifications set read_at = now() where user_id = :me and read_at is null", "me", Access.me());
    }
}
