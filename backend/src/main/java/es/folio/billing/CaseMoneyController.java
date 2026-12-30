package es.folio.billing;

import es.folio.audit.Audit;
import es.folio.common.ApiException;
import es.folio.common.Dates;
import es.folio.common.Db;
import es.folio.common.Page;
import es.folio.security.Access;
import es.folio.security.Can;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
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

/** Horas, gastos, provisiones de fondos y cuotas. Una provisión es dinero del cliente, no un ingreso. */
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
class CaseMoneyController {
    private final Db db;
    private final Access access;
    private final Audit audit;
    private final BillingService billing;
    private final TimeService time;

    record ExpenseInput(@NotNull(message = "Elija el expediente") UUID caseId, @NotNull @Pattern(regexp = "TASA|DESPLAZAMIENTO|NOTARIO|PROCURADOR|PERITO|OTRO") String kind, @NotNull @Pattern(regexp = "GASTO|SUPLIDO") String treatment, @NotBlank(message = "Describa el gasto") String description, @NotNull(message = "Indique la fecha") LocalDate incurredOn,
                        @NotNull(message = "Indique el importe") @DecimalMin(value = "0.01", message = "Debe ser mayor que cero") @Digits(integer = 10, fraction = 2, message = "Máximo dos decimales") BigDecimal amount, @DecimalMin("0") BigDecimal vatRate, UUID documentId, boolean billable) {}
    record ExpenseRow(UUID id, UUID caseId, String caseReference, String kind, String treatment, String description, LocalDate incurredOn, BigDecimal amount, BigDecimal vatRate, UUID documentId, String documentName, boolean billable, UUID invoiceId, String invoiceNumber, String createdByName) {}
    record RetainerInput(@NotNull(message = "Elija el expediente") UUID caseId, @NotBlank(message = "Indique el concepto") String concept, @NotNull(message = "Indique el importe") @DecimalMin(value = "0.01", message = "Debe ser mayor que cero") BigDecimal requestedAmount) {}
    record RetainerRow(UUID id, UUID caseId, String caseReference, UUID clientId, String clientName, String concept, BigDecimal requestedAmount, LocalDate requestedOn, boolean cancelled, BigDecimal received, BigDecimal used, BigDecimal returned, BigDecimal balance) {}
    record MovementInput(@NotNull @Pattern(regexp = "COBRO|APLICACION_FACTURA|APLICACION_SUPLIDO|DEVOLUCION") String kind, @NotNull(message = "Indique el importe") @DecimalMin(value = "0.01", message = "Debe ser mayor que cero") @Digits(integer = 10, fraction = 2, message = "Máximo dos decimales") BigDecimal amount, LocalDate movedOn, UUID invoiceId, String note, @NotBlank String idempotencyKey) {}
    record FeeInput(@NotNull(message = "Elija el cliente") UUID clientId, UUID caseId, @NotBlank(message = "Indique el concepto") String name, @NotNull @DecimalMin(value = "0.01", message = "Debe ser mayor que cero") BigDecimal amount, @NotNull @Pattern(regexp = "MENSUAL|TRIMESTRAL|ANUAL") String period, @NotNull(message = "Indique la fecha") LocalDate nextInvoiceOn, BigDecimal vatRate, boolean active) {}

    private static final String RETAINERS = """
            select r.id, r.case_id, k.reference case_reference, r.client_id, c.display_name client_name, r.concept, r.requested_amount, r.requested_on, r.cancelled_at is not null cancelled,
              coalesce(sum(m.amount) filter (where m.kind = 'COBRO'), 0) received, coalesce(sum(m.amount) filter (where m.kind like 'APLICACION%'), 0) used, coalesce(sum(m.amount) filter (where m.kind = 'DEVOLUCION'), 0) returned,
              coalesce(sum(case when m.kind = 'COBRO' then m.amount else -m.amount end), 0) balance
            from retainers r join cases k on k.id = r.case_id join clients c on c.id = r.client_id left join retainer_movements m on m.retainer_id = r.id where\s""";

    // ---------- Horas ----------
    @GetMapping("/time-entries")
    @Can("time.write")
    Page<TimeService.Row> time(@RequestParam(required = false) UUID caseId, @RequestParam(required = false) UUID userId, @RequestParam(required = false) LocalDate from, @RequestParam(required = false) LocalDate to, @RequestParam(required = false) Boolean pending, @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "50") int size) {
        return time.list(caseId, userId, from, to, pending, page, size);
    }

    @PostMapping("/time-entries")
    @Can("time.write")
    Map<String, UUID> addTime(@Valid @RequestBody TimeService.Input in) {
        return Map.of("id", time.add(in));
    }

    @PutMapping("/time-entries/{id}")
    @Can("time.write")
    void editTime(@PathVariable UUID id, @Valid @RequestBody TimeService.Input in) {
        time.edit(id, in);
    }

    @DeleteMapping("/time-entries/{id}")
    @Can("time.write")
    void deleteTime(@PathVariable UUID id) {
        time.delete(id);
    }

    // ---------- Gastos y suplidos ----------
    @GetMapping("/expenses")
    @Can("billing.read")
    Page<ExpenseRow> expenses(@RequestParam(required = false) UUID caseId, @RequestParam(required = false) String treatment, @RequestParam(required = false) Boolean pending, @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "50") int size) {
        return db.query("e.*, k.reference case_reference, d.name document_name, u.full_name created_by_name, coalesce(i.full_number, case when i.id is not null then 'Borrador' end) invoice_number", "expenses e join cases k on k.id = e.case_id left join documents d on d.id = e.document_id left join users u on u.id = e.created_by left join invoices i on i.id = e.invoice_id")
                .where("e.deleted_at is null").where(Access.caseScope("k"), "me", Access.me()).eq("e.case_id = :c", "c", caseId).eq("e.treatment = :t", "t", treatment).when(Boolean.TRUE.equals(pending), "e.billable and e.invoice_id is null").order(null, Map.of(), "e.incurred_on desc, e.created_at desc").page(ExpenseRow.class, page, size);
    }

    @PostMapping("/expenses")
    @Can("billing.write")
    @Transactional
    public Map<String, UUID> addExpense(@Valid @RequestBody ExpenseInput in) {
        access.requireCase(in.caseId);
        if (in.documentId != null) access.requireDocument(in.documentId);
        UUID id = db.insert("insert into expenses (case_id, kind, treatment, description, incurred_on, amount, vat_rate, document_id, billable) values (:c, :k, :t, :d, :i, :a, :v, :doc, :b)",
                "c", in.caseId, "k", in.kind, "t", in.treatment, "d", in.description.trim(), "i", in.incurredOn, "a", in.amount, "v", "SUPLIDO".equals(in.treatment) || in.vatRate == null ? BigDecimal.ZERO : in.vatRate, "doc", in.documentId, "b", in.billable);
        audit.log("CREAR", "GASTO", id, ("SUPLIDO".equals(in.treatment) ? "Suplido: " : "Gasto: ") + in.description + " (" + Money.eur(in.amount) + ")");
        return Map.of("id", id);
    }

    @DeleteMapping("/expenses/{id}")
    @Can("billing.write")
    @Transactional
    public void deleteExpense(@PathVariable UUID id) {
        UUID caseId = db.one(UUID.class, "select case_id from expenses where id = :id and deleted_at is null", "id", id).orElseThrow(() -> ApiException.notFound("Gasto"));
        access.requireCase(caseId);
        if (db.run("update expenses set deleted_at = now(), deleted_by = :me where id = :id and invoice_id is null", "me", Access.me(), "id", id) == 0) throw ApiException.conflict("Este gasto ya está en una factura");
        audit.log("ELIMINAR", "GASTO", id, "Gasto enviado a la papelera");
    }

    // ---------- Provisiones ----------
    @GetMapping("/retainers")
    @Can("billing.read")
    List<RetainerRow> retainers(@RequestParam(required = false) UUID caseId, @RequestParam(required = false) UUID clientId) {
        return db.list(RetainerRow.class, RETAINERS + Access.caseScope("k") + " and (:c::uuid is null or r.case_id = :c) and (:cl::uuid is null or r.client_id = :cl) group by r.id, k.reference, c.display_name order by r.requested_on desc, r.created_at desc", "me", Access.me(), "c", caseId, "cl", clientId);
    }

    @GetMapping("/retainers/{id}/movements")
    @Can("billing.read")
    List<Map<String, Object>> movements(@PathVariable UUID id) {
        retainer(id);
        return db.maps("select m.id, m.kind, m.amount, m.moved_on, i.full_number invoice_number, m.note, u.full_name author from retainer_movements m left join invoices i on i.id = m.invoice_id left join users u on u.id = m.created_by where m.retainer_id = :id order by m.moved_on, m.created_at", "id", id);
    }

    private RetainerRow retainer(UUID id) {
        return db.one(RetainerRow.class, RETAINERS + "r.id = :id and " + Access.caseScope("k") + " group by r.id, k.reference, c.display_name", "id", id, "me", Access.me()).orElseThrow(() -> ApiException.notFound("Provisión"));
    }

    @PostMapping("/retainers")
    @Can("billing.write")
    @Transactional
    public Map<String, UUID> requestRetainer(@Valid @RequestBody RetainerInput in) {
        access.requireCase(in.caseId);
        UUID id = db.insert("insert into retainers (client_id, case_id, concept, requested_amount) select client_id, id, :co, :a from cases where id = :c", "co", in.concept.trim(), "a", in.requestedAmount, "c", in.caseId);
        audit.log("CREAR", "PROVISION", id, "Provisión de fondos solicitada: " + Money.eur(in.requestedAmount));
        return Map.of("id", id);
    }

    @PostMapping("/retainers/{id}/movements")
    @Can("billing.write")
    @Transactional
    public Map<String, UUID> move(@PathVariable UUID id, @Valid @RequestBody MovementInput in) {
        db.one(UUID.class, "select id from retainers where id = :id for no key update", "id", id);
        RetainerRow r = retainer(id);
        var same = db.one(UUID.class, "select id from retainer_movements where idempotency_key = :k", "k", in.idempotencyKey);
        if (same.isPresent()) return Map.of("id", same.get());
        LocalDate on = in.movedOn == null ? LocalDate.now() : in.movedOn;
        if (on.isAfter(LocalDate.now())) throw ApiException.field("movedOn", "La fecha no puede ser futura");
        if (!"COBRO".equals(in.kind) && in.amount.compareTo(r.balance) > 0) throw ApiException.field("amount", "Supera el saldo de la provisión (" + Money.eur(r.balance) + ")");
        UUID invoice = null;
        if ("APLICACION_FACTURA".equals(in.kind)) {
            if (in.invoiceId == null) throw ApiException.field("invoiceId", "Elija la factura");
            if (!billing.invoice(in.invoiceId).clientId().equals(r.clientId)) throw ApiException.field("invoiceId", "La factura es de otro cliente");
            billing.pay(in.invoiceId, in.amount, on, "PROVISION", "Provisión de fondos: " + r.concept, "provision-" + in.idempotencyKey);
            invoice = in.invoiceId;
        }
        UUID m = db.insert("insert into retainer_movements (retainer_id, kind, amount, moved_on, invoice_id, note, idempotency_key) values (:r, :k, :a, :d, :i, :n, :key)", "r", id, "k", in.kind, "a", in.amount, "d", on, "i", invoice, "n", in.note, "key", in.idempotencyKey);
        audit.log("MOVIMIENTO", "PROVISION", id, r.concept + ": " + in.kind.toLowerCase().replace('_', ' ') + " de " + Money.eur(in.amount));
        return Map.of("id", m);
    }

    // ---------- Cuotas ----------
    @GetMapping("/recurring-fees")
    @Can("billing.read")
    List<Map<String, Object>> fees() {
        return db.maps("select f.id, f.client_id, c.display_name client_name, f.case_id, k.reference case_reference, f.name, f.amount, f.period, f.next_invoice_on, f.vat_rate, f.active from recurring_fees f join clients c on c.id = f.client_id left join cases k on k.id = f.case_id where (f.case_id is null and " + Access.clientScope("c") + " or f.case_id is not null and " + Access.caseScope("k") + ") order by f.active desc, f.next_invoice_on", "me", Access.me());
    }

    private Object[] fee(FeeInput in, UUID id) {
        access.requireClient(in.clientId);
        if (in.caseId != null) {
            access.requireCase(in.caseId);
            if (db.count("select count(*) from cases where id = :k and client_id = :c", "k", in.caseId, "c", in.clientId) == 0) throw ApiException.field("caseId", "El expediente es de otro cliente");
        }
        return new Object[] {"c", in.clientId, "k", in.caseId, "n", in.name.trim(), "a", in.amount, "p", in.period, "d", in.nextInvoiceOn, "v", in.vatRate == null ? BigDecimal.valueOf(21) : in.vatRate, "ac", in.active, "id", id};
    }

    @PostMapping("/recurring-fees")
    @Can("billing.write")
    @Transactional
    public Map<String, UUID> addFee(@Valid @RequestBody FeeInput in) {
        UUID id = db.insert("insert into recurring_fees (client_id, case_id, name, amount, period, next_invoice_on, vat_rate, active) values (:c, :k, :n, :a, :p, :d, :v, :ac)", fee(in, null));
        audit.log("CREAR", "CUOTA", id, "Cuota " + in.period.toLowerCase() + ": " + in.name + ", desde el " + Dates.es(in.nextInvoiceOn));
        return Map.of("id", id);
    }

    @PutMapping("/recurring-fees/{id}")
    @Can("billing.write")
    @Transactional
    public void editFee(@PathVariable UUID id, @Valid @RequestBody FeeInput in) {
        if (db.run("update recurring_fees set client_id = :c, case_id = :k, name = :n, amount = :a, period = :p, next_invoice_on = :d, vat_rate = :v, active = :ac where id = :id", fee(in, id)) == 0) throw ApiException.notFound("Cuota");
        audit.log("MODIFICAR", "CUOTA", id, "Cuota: " + in.name + (in.active ? "" : " (suspendida)"));
    }

    // ---------- Resumen económico del expediente ----------
    @GetMapping("/cases/{id}/economy")
    @Can("billing.read")
    Map<String, Object> economy(@PathVariable UUID id) {
        access.requireCase(id);
        return new LinkedHashMap<>(db.maps("""
                select k.fee_type, k.agreed_fee,
                  (select coalesce(sum(total), 0) from budgets where case_id = k.id and status = 'ACEPTADO' and deleted_at is null) budgeted,
                  (select coalesce(sum(subtotal), 0) from invoices where case_id = k.id and status <> 'BORRADOR') invoiced_base,
                  (select coalesce(sum(total), 0) from invoices where case_id = k.id and status <> 'BORRADOR') invoiced,
                  (select coalesce(sum(p.amount), 0) from payments p join invoices i on i.id = p.invoice_id where i.case_id = k.id) collected,
                  (select coalesce(sum(total - paid_amount), 0) from invoices where case_id = k.id and type = 'F1' and status in ('EMITIDA','PARCIAL')) outstanding,
                  (select coalesce(sum(minutes), 0) from time_entries where case_id = k.id and deleted_at is null) minutes,
                  (select coalesce(sum(amount), 0) from time_entries where case_id = k.id and deleted_at is null and billable and invoice_id is null) time_pending,
                  (select coalesce(sum(amount), 0) from expenses where case_id = k.id and deleted_at is null and treatment = 'GASTO') expenses,
                  (select coalesce(sum(amount), 0) from expenses where case_id = k.id and deleted_at is null and treatment = 'SUPLIDO') disbursements,
                  (select coalesce(sum(amount), 0) from expenses where case_id = k.id and deleted_at is null and billable and invoice_id is null) expenses_pending,
                  (select coalesce(sum(case when m.kind = 'COBRO' then m.amount else -m.amount end), 0) from retainer_movements m join retainers r on r.id = m.retainer_id where r.case_id = k.id) retainer_balance
                from cases k where k.id = :id""", "id", id).getFirst());
    }
}
