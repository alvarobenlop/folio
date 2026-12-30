package es.folio.billing;

import es.folio.audit.Audit;
import es.folio.common.ApiException;
import es.folio.common.Db;
import es.folio.common.Page;
import es.folio.data.Tables;
import es.folio.documents.Exporter;
import es.folio.security.Access;
import es.folio.security.Auth;
import es.folio.security.Can;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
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
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
class BillingController {
    private final BillingService service;
    private final EngagementService letters;
    private final Db db;
    private final Audit audit;

    record Decision(boolean accept, @NotBlank(message = "Indique quién comunica la decisión") String by) {}
    record IssueRequest(LocalDate issueDate) {}
    record RectifyRequest(@NotBlank(message = "Indique el motivo") String reason, @Pattern(regexp = "R1|R4") String type) {}
    record FromCase(@NotNull UUID caseId, List<UUID> timeEntryIds, List<UUID> expenseIds) {}
    record LetterInput(@NotBlank(message = "Indique el título") String title, @NotBlank(message = "El texto está vacío") String body) {}
    record TemplateInput(@NotBlank(message = "Indique el nombre") String name, @NotBlank(message = "El texto está vacío") String body) {}

    // ---------- Presupuestos ----------
    @GetMapping("/budgets")
    @Can("billing.read")
    Page<BillingService.Budget> budgets(@RequestParam(required = false) String q, @RequestParam(required = false) UUID clientId, @RequestParam(required = false) UUID caseId, @RequestParam(required = false) String status, @RequestParam(required = false) String sort, @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "25") int size) {
        return service.budgets(q, clientId, caseId, status, sort, page, size);
    }

    @GetMapping("/budgets/{id}")
    @Can("billing.read")
    Map<String, Object> budget(@PathVariable UUID id) {
        return Map.of("budget", service.budget(id), "lines", service.budgetLines(id));
    }

    @PostMapping("/budgets")
    @Can("billing.write")
    Map<String, UUID> createBudget(@Valid @RequestBody BillingService.BudgetInput in) {
        return Map.of("id", service.createBudget(in));
    }

    @PutMapping("/budgets/{id}")
    @Can("billing.write")
    void updateBudget(@PathVariable UUID id, @Valid @RequestBody BillingService.BudgetInput in) {
        service.updateBudget(id, in);
    }

    @PostMapping("/budgets/{id}/send")
    @Can("billing.write")
    void sendBudget(@PathVariable UUID id) {
        service.sendBudget(id);
    }

    @PostMapping("/budgets/{id}/decision")
    @Can("billing.write")
    void decideBudget(@PathVariable UUID id, @Valid @RequestBody Decision d) {
        service.decideBudget(id, d.accept, d.by.trim() + " (registrado por " + Auth.user().fullName() + ")", null);
    }

    @PostMapping("/budgets/{id}/duplicate")
    @Can("billing.write")
    Map<String, UUID> duplicateBudget(@PathVariable UUID id) {
        return Map.of("id", service.duplicateBudget(id));
    }

    @PostMapping("/budgets/{id}/invoice")
    @Can("billing.write")
    Map<String, UUID> invoiceBudget(@PathVariable UUID id) {
        return Map.of("id", service.invoiceFromBudget(id));
    }

    @PostMapping("/budgets/{id}/letter")
    @Can("billing.write")
    Map<String, UUID> letterFromBudget(@PathVariable UUID id) {
        service.budget(id);
        return Map.of("id", letters.fromBudget(id, Access.me()));
    }

    @DeleteMapping("/budgets/{id}")
    @Can("billing.write")
    void deleteBudget(@PathVariable UUID id) {
        service.deleteBudget(id);
    }

    @GetMapping("/budgets/{id}/export")
    @Can("billing.read")
    ResponseEntity<byte[]> exportBudget(@PathVariable UUID id, @RequestParam(defaultValue = "pdf") String format) {
        BillingService.Budget b = service.budget(id);
        return Exporter.response(service.budgetDocument(b), format, "Presupuesto " + b.number());
    }

    // ---------- Hojas de encargo ----------
    @GetMapping("/letters")
    @Can("billing.read")
    List<EngagementService.Letter> letters(@RequestParam(required = false) UUID caseId) {
        return letters.list(caseId);
    }

    @GetMapping("/letters/{id}")
    @Can("billing.read")
    EngagementService.Letter letter(@PathVariable UUID id) {
        return letters.get(id);
    }

    @PutMapping("/letters/{id}")
    @Can("billing.write")
    void editLetter(@PathVariable UUID id, @Valid @RequestBody LetterInput in) {
        letters.edit(id, in.title, in.body);
    }

    @PostMapping("/letters/{id}/send")
    @Can("billing.write")
    void sendLetter(@PathVariable UUID id) {
        letters.send(id);
    }

    @GetMapping("/letters/{id}/export")
    @Can("billing.read")
    ResponseEntity<byte[]> exportLetter(@PathVariable UUID id, @RequestParam(defaultValue = "pdf") String format) {
        EngagementService.Letter l = letters.get(id);
        return Exporter.response(letters.document(l), format, l.title());
    }

    // ---------- Facturas ----------
    @GetMapping("/invoices")
    @Can("billing.read")
    Page<BillingService.Invoice> invoices(@RequestParam(required = false) String q, @RequestParam(required = false) UUID clientId, @RequestParam(required = false) UUID caseId, @RequestParam(required = false) String status, @RequestParam(required = false) LocalDate from, @RequestParam(required = false) LocalDate to, @RequestParam(required = false) String sort, @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "25") int size) {
        return service.invoices(q, clientId, caseId, status, from, to, sort, page, size);
    }

    @GetMapping("/invoices/{id}")
    @Can("billing.read")
    Map<String, Object> invoice(@PathVariable UUID id) {
        return Map.of("invoice", service.invoice(id), "lines", service.invoiceLines(id), "payments", service.payments(id));
    }

    @PostMapping("/invoices")
    @Can("billing.write")
    Map<String, UUID> createInvoice(@Valid @RequestBody BillingService.InvoiceInput in) {
        return Map.of("id", service.createInvoice(in));
    }

    @PostMapping("/invoices/from-case")
    @Can("billing.write")
    Map<String, UUID> fromCase(@Valid @RequestBody FromCase r) {
        return Map.of("id", service.invoiceFromCase(r.caseId, r.timeEntryIds, r.expenseIds));
    }

    @PutMapping("/invoices/{id}")
    @Can("billing.write")
    void updateInvoice(@PathVariable UUID id, @Valid @RequestBody BillingService.InvoiceInput in) {
        service.updateInvoice(id, in);
    }

    @DeleteMapping("/invoices/{id}")
    @Can("billing.write")
    void deleteInvoice(@PathVariable UUID id) {
        service.deleteInvoice(id);
    }

    @PostMapping("/invoices/{id}/issue")
    @Can("billing.issue")
    Map<String, String> issue(@PathVariable UUID id, @RequestBody(required = false) IssueRequest r) {
        return Map.of("number", service.issue(id, r == null ? null : r.issueDate));
    }

    @PostMapping("/invoices/{id}/rectify")
    @Can("billing.issue")
    Map<String, UUID> rectify(@PathVariable UUID id, @Valid @RequestBody RectifyRequest r) {
        return Map.of("id", service.rectify(id, r.reason.trim(), r.type));
    }

    @PostMapping("/invoices/{id}/payments")
    @Can("billing.write")
    Map<String, UUID> pay(@PathVariable UUID id, @Valid @RequestBody BillingService.PaymentInput in) {
        return Map.of("id", service.pay(id, in));
    }

    @GetMapping("/invoices/{id}/export")
    @Can("billing.read")
    ResponseEntity<byte[]> exportInvoice(@PathVariable UUID id, @RequestParam(defaultValue = "pdf") String format) {
        BillingService.Invoice i = service.invoice(id);
        return Exporter.response(service.invoiceDocument(i), format, i.fullNumber() == null ? "Borrador" : "Factura " + i.fullNumber());
    }

    @GetMapping("/invoices/chain")
    @Can("billing.issue")
    Map<String, Object> chain() {
        return service.verifyChain();
    }

    // ---------- Conciliación bancaria ----------
    record Match(int row, LocalDate date, String concept, BigDecimal amount, UUID invoiceId, String invoiceNumber, String clientName, BigDecimal pending, String confidence, String key) {}
    record Open(UUID id, String fullNumber, String clientName, BigDecimal pending) {}

    /** Propone correspondencias entre un extracto CSV y las facturas abiertas. No registra nada: cada cobro lo confirma una persona. */
    @PostMapping(value = "/invoices/reconcile", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Can("billing.write")
    List<Match> reconcile(@RequestPart("file") MultipartFile file) throws IOException {
        List<List<String>> rows = Tables.read(file.getOriginalFilename(), file.getBytes(), 5000);
        if (rows.size() < 2) throw ApiException.field("file", "El extracto está vacío");
        List<String> h = rows.getFirst().stream().map(s -> es.folio.ai.LegalReader.plain(s)).toList();
        int d = column(h, "fecha");
        int c = column(h, "concepto", "descripcion", "observaciones");
        int a = column(h, "importe", "cantidad");
        List<Open> open = db.list(Open.class, "select i.id, i.full_number, c.display_name client_name, i.total - i.paid_amount pending from invoices i join clients c on c.id = i.client_id where i.type = 'F1' and i.status in ('EMITIDA','PARCIAL') and " + Access.optionalCaseScope("i", "created_by"), "me", Access.me());
        List<Match> out = new ArrayList<>();
        for (int i = 1; i < rows.size(); i++) {
            List<String> r = rows.get(i);
            BigDecimal amount = Tables.number(cell(r, a));
            LocalDate date = Tables.date(cell(r, d));
            String concept = cell(r, c);
            if (amount == null || amount.signum() <= 0 || date == null) continue;
            String text = es.folio.ai.LegalReader.plain(concept).replaceAll("[^a-z0-9]", "");
            Open hit = open.stream().filter(o -> text.contains(o.fullNumber.toLowerCase().replaceAll("[^a-z0-9]", ""))).findFirst().orElse(null);
            String confidence = "ALTA";
            if (hit == null) {
                List<Open> same = open.stream().filter(o -> o.pending.compareTo(amount) == 0).toList();
                hit = same.stream().filter(o -> java.util.Arrays.stream(es.folio.ai.LegalReader.plain(o.clientName).split("\\s+")).filter(w -> w.length() > 3).anyMatch(text::contains)).findFirst().orElse(same.size() == 1 ? same.getFirst() : null);
                confidence = "MEDIA";
            }
            if (hit != null && amount.compareTo(hit.pending) > 0) hit = null;
            // La clave deriva del apunte: repetir el mismo extracto no duplica cobros.
            String key = "banco-" + es.folio.common.Crypto.sha256(date + "|" + amount + "|" + concept + "|" + rows.subList(0, i).stream().filter(x -> x.equals(r)).count()).substring(0, 32);
            boolean done = db.count("select count(*) from payments where idempotency_key = :k", "k", key) > 0;
            out.add(new Match(i, date, concept, amount, done || hit == null ? null : hit.id, done || hit == null ? null : hit.fullNumber, hit == null ? null : hit.clientName, hit == null ? null : hit.pending, done ? "REGISTRADO" : hit == null ? "SIN_COINCIDENCIA" : confidence, key));
        }
        return out;
    }

    private static int column(List<String> h, String... names) {
        for (String n : names) for (int i = 0; i < h.size(); i++) if (h.get(i).contains(n)) return i;
        throw ApiException.field("file", "Falta la columna «" + names[0] + "» en la primera fila");
    }

    private static String cell(List<String> r, int i) {
        return i < r.size() ? r.get(i) : "";
    }

    // ---------- Plantillas ----------
    @GetMapping("/templates")
    @Can("cases.read")
    List<Map<String, Object>> templates() {
        return db.maps("select id, kind, name, body, updated_at from document_templates order by name");
    }

    @PutMapping("/templates/{id}")
    @Can("settings.manage")
    @Transactional
    public void editTemplate(@PathVariable UUID id, @Valid @RequestBody TemplateInput in) {
        if (db.run("update document_templates set name = :n, body = :b, updated_at = now() where id = :id", "n", in.name.trim(), "b", in.body, "id", id) == 0) throw ApiException.notFound("Plantilla");
        audit.log("CONFIGURACION", "PLANTILLA", id, "Plantilla modificada: " + in.name);
    }

    /** Totales de facturación para la cabecera del módulo. */
    @GetMapping("/billing/summary")
    @Can("billing.read")
    Map<String, Object> summary() {
        String scope = Access.optionalCaseScope("i", "created_by");
        return new LinkedHashMap<>(db.maps("""
                select coalesce(sum(i.total) filter (where i.status <> 'BORRADOR' and i.issue_date >= date_trunc('month', current_date)), 0) invoiced_month,
                       coalesce(sum(i.total - i.paid_amount) filter (where i.type = 'F1' and i.status in ('EMITIDA','PARCIAL')), 0) outstanding,
                       coalesce(sum(i.total - i.paid_amount) filter (where i.type = 'F1' and i.status in ('EMITIDA','PARCIAL') and i.due_date < current_date), 0) overdue,
                       count(*) filter (where i.status = 'BORRADOR') drafts,
                       (select coalesce(sum(p.amount), 0) from payments p join invoices i on i.id = p.invoice_id where p.paid_on >= date_trunc('month', current_date) and %1$s) collected_month
                from invoices i where i.deleted_at is null and %1$s""".formatted(scope), "me", Access.me()).getFirst());
    }
}
