package es.folio.billing;

import es.folio.audit.Audit;
import es.folio.automation.DomainEvent;
import es.folio.common.ApiException;
import es.folio.common.Dates;
import es.folio.common.Db;
import es.folio.common.Page;
import es.folio.documents.Exporter;
import es.folio.documents.Templates;
import es.folio.security.Access;
import es.folio.security.Auth;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Presupuestos, facturas y cobros. Toda factura emitida queda numerada, encadenada e inalterable. */
@Service
@RequiredArgsConstructor
public class BillingService {
    private final Db db;
    private final Access access;
    private final Audit audit;
    private final Templates templates;
    private final ApplicationEventPublisher events;

    public record LineInput(@NotNull @Pattern(regexp = "HONORARIOS|GASTO|SUPLIDO") String kind, @NotBlank(message = "Describa el concepto") @Size(max = 500) String description, @NotNull(message = "Indique la cantidad") @DecimalMin(value = "0.01", message = "Debe ser mayor que cero") @Digits(integer = 8, fraction = 2, message = "Máximo dos decimales") BigDecimal quantity,
                            @NotNull(message = "Indique el precio") @DecimalMin(value = "0", message = "No puede ser negativo") @Digits(integer = 10, fraction = 2, message = "Máximo dos decimales") BigDecimal unitPrice, @DecimalMin("0") @DecimalMax(value = "100", message = "Máximo 100 %") BigDecimal discountPct, @DecimalMin("0") @DecimalMax("30") BigDecimal vatRate) {}
    public record BudgetInput(@NotNull(message = "Elija el cliente") UUID clientId, UUID caseId, @NotBlank(message = "Indique el título") @Size(max = 250) String title, String description, LocalDate issueDate, LocalDate validUntil, String paymentTerms, String conditions, @DecimalMin("0") @DecimalMax("50") BigDecimal irpfRate, @NotEmpty(message = "Añada al menos una línea") List<@Valid LineInput> lines, Integer version) {}
    public record InvoiceInput(@NotNull(message = "Elija el cliente") UUID clientId, UUID caseId, @Pattern(regexp = "[A-Z0-9]{1,6}", message = "Hasta seis letras o números") String series, LocalDate dueDate, @Pattern(regexp = "TRANSFERENCIA|EFECTIVO|TARJETA|DOMICILIACION|OTRO") String paymentMethod, @DecimalMin("0") @DecimalMax("50") BigDecimal irpfRate, String notes, @NotEmpty(message = "Añada al menos una línea") List<@Valid LineInput> lines, Integer version) {}
    public record LineRow(UUID id, String kind, String description, BigDecimal quantity, BigDecimal unitPrice, BigDecimal discountPct, BigDecimal vatRate, BigDecimal base, BigDecimal vat) {}
    public record Budget(UUID id, String number, UUID clientId, String clientName, UUID caseId, String caseReference, String title, String description, LocalDate issueDate, LocalDate validUntil, String paymentTerms, String conditions, String status, BigDecimal irpfRate, BigDecimal subtotal, BigDecimal vatAmount, BigDecimal irpfAmount, BigDecimal disbursements, BigDecimal total,
                         Instant sentAt, Instant decidedAt, String decidedByName, UUID invoiceId, UUID letterId, int version) {}
    public record Invoice(UUID id, String fullNumber, String series, String type, UUID clientId, String clientName, UUID caseId, String caseReference, UUID budgetId, LocalDate issueDate, LocalDate dueDate, String status, boolean overdue, String paymentMethod, String customerName, String customerTaxId, String customerAddress, String issuerName, String issuerTaxId, String issuerAddress,
                          BigDecimal irpfRate, BigDecimal subtotal, BigDecimal vatAmount, BigDecimal irpfAmount, BigDecimal disbursements, BigDecimal total, BigDecimal paidAmount, String notes, UUID rectifiesId, String rectifiesNumber, UUID rectifiedById, String rectifiedByNumber, String rectificationReason, String hash, int version) {}
    public record Payment(UUID id, UUID invoiceId, BigDecimal amount, LocalDate paidOn, String method, String reference, String createdByName, Instant createdAt) {}
    public record PaymentInput(@NotNull(message = "Indique el importe") @DecimalMin(value = "0.01", message = "Debe ser mayor que cero") @Digits(integer = 10, fraction = 2, message = "Máximo dos decimales") BigDecimal amount, LocalDate paidOn, @NotNull(message = "Elija la forma de pago") @Pattern(regexp = "TRANSFERENCIA|EFECTIVO|TARJETA|DOMICILIACION|OTRO") String method, String reference, @NotBlank String idempotencyKey) {}
    record Client(String displayName, String taxId, String address, String place, String kind) {}
    record Billable(UUID id, String description, BigDecimal amount, BigDecimal quantity, BigDecimal rate, String treatment, BigDecimal vatRate) {}

    private static final String BUDGETS = "budgets b join clients c on c.id = b.client_id left join cases k on k.id = b.case_id";
    private static final String BUDGET_COLS = "b.*, c.display_name client_name, k.reference case_reference, (select i.id from invoices i where i.budget_id = b.id and i.deleted_at is null limit 1) invoice_id, (select l.id from engagement_letters l where l.budget_id = b.id) letter_id";
    private static final String INVOICES = "invoices i join clients c on c.id = i.client_id left join cases k on k.id = i.case_id left join invoices ro on ro.id = i.rectifies_id left join invoices rb on rb.rectifies_id = i.id and rb.deleted_at is null left join invoice_records ir on ir.invoice_id = i.id";
    private static final String OVERDUE = "(i.status in ('EMITIDA','PARCIAL') and i.type = 'F1' and i.due_date < current_date)";
    private static final String INVOICE_COLS = "i.*, " + OVERDUE + " overdue, c.display_name client_name, k.reference case_reference, ro.full_number rectifies_number, rb.id rectified_by_id, rb.full_number rectified_by_number, ir.hash";

    // ---------- Presupuestos ----------
    @Transactional(readOnly = true)
    public Page<Budget> budgets(String q, UUID clientId, UUID caseId, String status, String sort, int page, int size) {
        return db.query(BUDGET_COLS, BUDGETS).where("b.deleted_at is null").where(Access.optionalCaseScope("b", "created_by"), "me", Access.me()).search("f_norm(b.number || ' ' || b.title || ' ' || c.display_name)", q).eq("b.client_id = :c", "c", clientId).eq("b.case_id = :k", "k", caseId).eq("b.status = :s", "s", status)
                .order(sort, Map.of("number", "b.number", "clientName", "c.display_name", "issueDate", "b.issue_date", "total", "b.total"), "b.issue_date desc, b.number desc").page(Budget.class, page, size);
    }

    public Budget budget(UUID id) {
        Auth.require("billing.read");
        return db.one(Budget.class, "select " + BUDGET_COLS + " from " + BUDGETS + " where b.id = :id and b.deleted_at is null and " + Access.optionalCaseScope("b", "created_by"), "id", id, "me", Access.me()).orElseThrow(() -> ApiException.notFound("Presupuesto"));
    }

    public List<LineRow> budgetLines(UUID id) {
        return db.list(LineRow.class, "select id, kind, description, quantity, unit_price, discount_pct, vat_rate, base, vat from budget_lines where budget_id = :id order by position", "id", id);
    }

    private UUID checkOwner(UUID clientId, UUID caseId) {
        if (caseId == null) {
            access.requireClient(clientId);
            return clientId;
        }
        access.requireCase(caseId);
        UUID owner = db.one(UUID.class, "select client_id from cases where id = :c", "c", caseId).orElseThrow();
        if (!owner.equals(clientId)) throw ApiException.field("caseId", "El expediente es de otro cliente");
        return owner;
    }

    private static List<Money.Line> lines(List<LineInput> in) {
        return in.stream().map(l -> Money.line(l.kind, l.description.trim(), l.quantity, l.unitPrice, l.discountPct, l.vatRate)).toList();
    }

    @Transactional
    public UUID createBudget(BudgetInput in) {
        Auth.require("billing.write");
        checkOwner(in.clientId, in.caseId);
        LocalDate issue = in.issueDate == null ? LocalDate.now() : in.issueDate;
        UUID id = db.insert("insert into budgets (number, client_id, case_id, title, issue_date, valid_until, created_by) values (:n, :c, :k, :t, :i, :v, :me)", "n", "P" + issue.getYear() + "/" + String.format("%03d", next("PRESUPUESTO", issue.getYear())), "c", in.clientId, "k", in.caseId, "t", in.title.trim(), "i", issue, "v", issue.plusDays(30), "me", Access.me());
        writeBudget(id, in);
        audit.log("CREAR", "PRESUPUESTO", id, "Presupuesto " + budget(id).number + ": " + in.title);
        return id;
    }

    private void writeBudget(UUID id, BudgetInput in) {
        Money.Totals t = Money.totals(lines(in.lines), in.irpfRate);
        LocalDate issue = in.issueDate == null ? LocalDate.now() : in.issueDate;
        LocalDate valid = in.validUntil == null ? issue.plusDays(30) : in.validUntil;
        if (valid.isBefore(issue)) throw ApiException.field("validUntil", "La validez termina antes de la fecha del presupuesto");
        int n = db.run("update budgets set client_id = :c, case_id = :k, title = :t, description = :d, issue_date = :i, valid_until = :v, payment_terms = :p, conditions = :co, irpf_rate = :ir, subtotal = :s, vat_amount = :va, irpf_amount = :ia, disbursements = :di, total = :to, version = version + 1, updated_at = now() where id = :id and version = coalesce(:ver, version)",
                "c", in.clientId, "k", in.caseId, "t", in.title.trim(), "d", in.description, "i", issue, "v", valid, "p", in.paymentTerms, "co", in.conditions, "ir", in.irpfRate == null ? BigDecimal.ZERO : in.irpfRate, "s", t.subtotal(), "va", t.vat(), "ia", t.irpf(), "di", t.disbursements(), "to", t.total(), "id", id, "ver", in.version);
        if (n == 0) throw new OptimisticLockingFailureException("presupuesto");
        db.run("delete from budget_lines where budget_id = :id", "id", id);
        insertLines("budget_lines (budget_id", id, t.lines());
    }

    private void insertLines(String target, UUID id, List<Money.Line> lines) {
        for (int i = 0; i < lines.size(); i++) {
            Money.Line l = lines.get(i);
            db.run("insert into " + target + ", position, kind, description, quantity, unit_price, discount_pct, vat_rate, base, vat) values (:id, :p, :k, :d, :q, :u, :di, :vr, :b, :v)", "id", id, "p", i, "k", l.kind(), "d", l.description(), "q", l.quantity(), "u", l.unitPrice(), "di", l.discountPct(), "vr", l.vatRate(), "b", l.base(), "v", l.vat());
        }
    }

    @Transactional
    public void updateBudget(UUID id, BudgetInput in) {
        Auth.require("billing.write");
        Budget b = budget(id);
        if (!"BORRADOR".equals(b.status)) throw ApiException.conflict("El presupuesto ya se envió: duplíquelo para cambiarlo");
        checkOwner(in.clientId, in.caseId);
        writeBudget(id, in);
        audit.log("MODIFICAR", "PRESUPUESTO", id, "Presupuesto " + b.number);
    }

    @Transactional
    public void sendBudget(UUID id) {
        Auth.require("billing.write");
        Budget b = budget(id);
        if (!"BORRADOR".equals(b.status)) throw ApiException.conflict("El presupuesto ya se envió");
        db.run("update budgets set status = 'ENVIADO', sent_at = now(), version = version + 1 where id = :id", "id", id);
        audit.log("ENVIAR", "PRESUPUESTO", id, "Presupuesto " + b.number + " puesto a disposición del cliente");
        events.publishEvent(new es.folio.automation.PortalNews(b.clientId, "PRESUPUESTO", "Presupuesto pendiente de su decisión: " + b.title, "/portal/economia", "presupuesto-" + id));
    }

    /** by: nombre de quien decide. clientId: solo cuando decide el propio cliente desde el portal. */
    @Transactional
    public void decideBudget(UUID id, boolean accept, String by, UUID clientId) {
        Budget b = clientId == null ? budget(id) : db.one(Budget.class, "select " + BUDGET_COLS + " from " + BUDGETS + " where b.id = :id and b.client_id = :c and b.deleted_at is null and b.status <> 'BORRADOR'", "id", id, "c", clientId).orElseThrow(() -> ApiException.notFound("Presupuesto"));
        if (clientId == null) Auth.require("billing.write");
        if (b.validUntil.isBefore(LocalDate.now()) && accept) throw ApiException.conflict("El presupuesto caducó el " + Dates.es(b.validUntil));
        if (db.run("update budgets set status = :s, decided_at = now(), decided_by_name = :b, version = version + 1 where id = :id and status = 'ENVIADO'", "s", accept ? "ACEPTADO" : "RECHAZADO", "b", by, "id", id) == 0) throw ApiException.conflict("El presupuesto no está pendiente de respuesta");
        audit.log(accept ? "ACEPTAR" : "RECHAZAR", "PRESUPUESTO", id, "Presupuesto " + b.number + (accept ? " aceptado por " : " rechazado por ") + by);
        if (accept) {
            Map<String, Object> d = new java.util.HashMap<>(Map.of("name", "Presupuesto " + b.number, "clientId", b.clientId));
            if (b.caseId != null) {
                d.put("caseId", b.caseId);
                db.one(UUID.class, "select responsible_id from cases where id = :c", "c", b.caseId).ifPresent(u -> d.put("responsibleId", u));
            } else db.one(UUID.class, "select created_by from budgets where id = :b and created_by is not null", "b", id).ifPresent(u -> d.put("responsibleId", u));
            events.publishEvent(new DomainEvent("PRESUPUESTO_ACEPTADO", id, d));
        }
    }

    @Transactional
    public UUID duplicateBudget(UUID id) {
        Budget b = budget(id);
        return createBudget(new BudgetInput(b.clientId, b.caseId, b.title, b.description, null, null, b.paymentTerms, b.conditions, b.irpfRate, inputs(budgetLines(id)), null));
    }

    private static List<LineInput> inputs(List<LineRow> rows) {
        return rows.stream().map(l -> new LineInput(l.kind, l.description, l.quantity, l.unitPrice, l.discountPct, l.vatRate)).toList();
    }

    @Transactional
    public void deleteBudget(UUID id) {
        Auth.require("billing.write");
        Budget b = budget(id);
        if (!"BORRADOR".equals(b.status)) throw ApiException.conflict("Solo se eliminan presupuestos en borrador");
        db.run("update budgets set deleted_at = now(), deleted_by = :me where id = :id", "me", Access.me(), "id", id);
        audit.log("ELIMINAR", "PRESUPUESTO", id, "Presupuesto " + b.number + " enviado a la papelera");
    }

    private int next(String scope, int year) {
        return (int) db.count("insert into number_counters (scope, year, last_number) values (:s, :y, 1) on conflict (org_id, scope, year) do update set last_number = number_counters.last_number + 1 returning last_number", "s", scope, "y", year);
    }

    // ---------- Facturas ----------
    @Transactional(readOnly = true)
    public Page<Invoice> invoices(String q, UUID clientId, UUID caseId, String status, LocalDate from, LocalDate to, String sort, int page, int size) {
        boolean overdue = "VENCIDA".equals(status);
        return db.query(INVOICE_COLS, INVOICES).where("i.deleted_at is null").where(Access.optionalCaseScope("i", "created_by"), "me", Access.me()).search("f_norm(coalesce(i.full_number, 'borrador') || ' ' || c.display_name || ' ' || coalesce(k.reference, ''))", q).eq("i.client_id = :c", "c", clientId).eq("i.case_id = :k", "k", caseId)
                .when(overdue, OVERDUE).eq("i.status = :s", "s", overdue ? null : status).eq("i.issue_date >= :f", "f", from).eq("i.issue_date <= :t", "t", to)
                .order(sort, Map.of("fullNumber", "i.full_number", "clientName", "c.display_name", "issueDate", "i.issue_date", "dueDate", "i.due_date", "total", "i.total"), "i.issue_date desc nulls first, i.number desc nulls first, i.created_at desc").page(Invoice.class, page, size);
    }

    public Invoice invoice(UUID id) {
        Auth.require("billing.read");
        return db.one(Invoice.class, "select " + INVOICE_COLS + " from " + INVOICES + " where i.id = :id and i.deleted_at is null and " + Access.optionalCaseScope("i", "created_by"), "id", id, "me", Access.me()).orElseThrow(() -> ApiException.notFound("Factura"));
    }

    /** Factura visible para el cliente en su portal: solo emitidas. */
    public Invoice clientInvoice(UUID id, UUID clientId) {
        return db.one(Invoice.class, "select " + INVOICE_COLS + " from " + INVOICES + " where i.id = :id and i.client_id = :c and i.status <> 'BORRADOR'", "id", id, "c", clientId).orElseThrow(() -> ApiException.notFound("Factura"));
    }

    public Budget clientBudget(UUID id, UUID clientId) {
        return db.one(Budget.class, "select " + BUDGET_COLS + " from " + BUDGETS + " where b.id = :id and b.client_id = :c and b.status <> 'BORRADOR' and b.deleted_at is null", "id", id, "c", clientId).orElseThrow(() -> ApiException.notFound("Presupuesto"));
    }

    public List<LineRow> invoiceLines(UUID id) {
        return db.list(LineRow.class, "select id, kind, description, quantity, unit_price, discount_pct, vat_rate, base, vat from invoice_lines where invoice_id = :id order by position", "id", id);
    }

    public List<Payment> payments(UUID id) {
        return db.list(Payment.class, "select p.id, p.invoice_id, p.amount, p.paid_on, p.method, p.reference, u.full_name created_by_name, p.created_at from payments p left join users u on u.id = p.created_by where p.invoice_id = :id order by p.paid_on, p.created_at", "id", id);
    }

    @Transactional
    public UUID createInvoice(InvoiceInput in) {
        Auth.require("billing.write");
        checkOwner(in.clientId, in.caseId);
        return draft(in, null, Access.me());
    }

    private UUID draft(InvoiceInput in, UUID budgetId, UUID author) {
        UUID id = db.insert("insert into invoices (series, client_id, case_id, budget_id, created_by) values (:s, :c, :k, :b, :me)", "s", in.series == null ? "A" : in.series, "c", in.clientId, "k", in.caseId, "b", budgetId, "me", author);
        writeInvoice(id, in);
        audit.log("CREAR", "FACTURA", id, "Borrador de factura");
        return id;
    }

    private void writeInvoice(UUID id, InvoiceInput in) {
        Money.Totals t = Money.totals(lines(in.lines), in.irpfRate);
        int n = db.run("update invoices set series = coalesce(:se, series), client_id = :c, case_id = :k, due_date = :du, payment_method = coalesce(:pm, payment_method), irpf_rate = :ir, notes = :no, subtotal = :s, vat_amount = :va, irpf_amount = :ia, disbursements = :di, total = :to, version = version + 1, updated_at = now() where id = :id and status = 'BORRADOR' and version = coalesce(:ver, version)",
                "se", in.series, "c", in.clientId, "k", in.caseId, "du", in.dueDate, "pm", in.paymentMethod, "ir", in.irpfRate == null ? BigDecimal.ZERO : in.irpfRate, "no", in.notes, "s", t.subtotal(), "va", t.vat(), "ia", t.irpf(), "di", t.disbursements(), "to", t.total(), "id", id, "ver", in.version);
        if (n == 0) throw new OptimisticLockingFailureException("factura");
        db.run("delete from invoice_lines where invoice_id = :id", "id", id);
        insertLines("invoice_lines (invoice_id", id, t.lines());
    }

    @Transactional
    public void updateInvoice(UUID id, InvoiceInput in) {
        Auth.require("billing.write");
        Invoice i = invoice(id);
        if (!"BORRADOR".equals(i.status)) throw ApiException.conflict("Una factura emitida no se modifica: emita una rectificativa");
        checkOwner(in.clientId, in.caseId);
        writeInvoice(id, in);
        audit.log("MODIFICAR", "FACTURA", id, "Borrador de factura para " + i.clientName);
    }

    @Transactional
    public void deleteInvoice(UUID id) {
        Auth.require("billing.write");
        Invoice i = invoice(id);
        if (!"BORRADOR".equals(i.status)) throw ApiException.conflict("Una factura emitida no se elimina: emita una rectificativa");
        release(id);
        db.run("update invoices set deleted_at = now(), deleted_by = :me, budget_id = null where id = :id", "me", Access.me(), "id", id);
        audit.log("ELIMINAR", "FACTURA", id, "Borrador de factura enviado a la papelera");
    }

    private void release(UUID invoice) {
        db.run("update time_entries set invoice_id = null where invoice_id = :i", "i", invoice);
        db.run("update expenses set invoice_id = null where invoice_id = :i", "i", invoice);
    }

    private BigDecimal defaultIrpf(UUID clientId) {
        // Un particular no está obligado a retener.
        return db.one(BigDecimal.class, "select case when c.kind = 'PERSONA_FISICA' then 0 else o.default_irpf end from clients c join organizations o on o.id = c.org_id where c.id = :c", "c", clientId).orElse(BigDecimal.ZERO);
    }

    @Transactional
    public UUID invoiceFromBudget(UUID budgetId) {
        Auth.require("billing.write");
        Budget b = budget(budgetId);
        if (!"ACEPTADO".equals(b.status)) throw ApiException.conflict("Solo se facturan presupuestos aceptados");
        if (b.invoiceId != null) throw ApiException.conflict("Este presupuesto ya tiene factura");
        return draft(new InvoiceInput(b.clientId, b.caseId, "A", null, null, b.irpfRate, "Según presupuesto " + b.number, inputs(budgetLines(budgetId)), null), budgetId, Access.me());
    }

    /** Borrador con las horas y gastos elegidos, que quedan bloqueados para no facturarse dos veces. */
    @Transactional
    public UUID invoiceFromCase(UUID caseId, List<UUID> time, List<UUID> expenses) {
        Auth.require("billing.write");
        access.requireCase(caseId);
        UUID client = db.one(UUID.class, "select client_id from cases where id = :c", "c", caseId).orElseThrow();
        String ids = "{" + String.join(",", (time == null ? List.<UUID>of() : time).stream().map(UUID::toString).toList()) + "}";
        String exp = "{" + String.join(",", (expenses == null ? List.<UUID>of() : expenses).stream().map(UUID::toString).toList()) + "}";
        List<LineInput> lines = new ArrayList<>();
        for (Billable b : db.list(Billable.class, "select t.id, to_char(t.worked_on, 'DD/MM/YYYY') || ' ' || t.activity_type || coalesce(': ' || t.description, '') description, t.amount, round(t.minutes / 60.0, 2) quantity, t.rate, null treatment, null::numeric vat_rate from time_entries t where t.id = any(:ids::uuid[]) and t.case_id = :c and t.billable and t.invoice_id is null and t.deleted_at is null order by t.worked_on for no key update", "ids", ids, "c", caseId)) {
            // Si horas × tarifa no coincide por redondeo del cuarto de hora, manda el importe registrado.
            boolean exact = Money.round(b.quantity.multiply(b.rate)).compareTo(b.amount) == 0;
            lines.add(new LineInput("HONORARIOS", b.description, exact ? b.quantity : BigDecimal.ONE, exact ? b.rate : b.amount, null, BigDecimal.valueOf(21)));
        }
        for (Billable b : db.list(Billable.class, "select e.id, e.description, e.amount, 1::numeric quantity, null::numeric rate, e.treatment, e.vat_rate from expenses e where e.id = any(:ids::uuid[]) and e.case_id = :c and e.billable and e.invoice_id is null and e.deleted_at is null order by e.incurred_on for no key update", "ids", exp, "c", caseId)) {
            lines.add(new LineInput(b.treatment, b.description, BigDecimal.ONE, b.amount, null, b.vatRate));
        }
        if (lines.isEmpty()) throw ApiException.invalid("Elija horas o gastos pendientes de facturar");
        UUID id = draft(new InvoiceInput(client, caseId, "A", null, null, defaultIrpf(client), null, lines, null), null, Access.me());
        db.run("update time_entries set invoice_id = :i where id = any(:ids::uuid[]) and case_id = :c and billable and invoice_id is null", "i", id, "ids", ids, "c", caseId);
        db.run("update expenses set invoice_id = :i where id = any(:ids::uuid[]) and case_id = :c and billable and invoice_id is null", "i", id, "ids", exp, "c", caseId);
        return id;
    }

    /** Cuotas periódicas: crea borradores, nunca facturas emitidas. Sin sesión. */
    public int runRecurring(LocalDate today) {
        record Fee(UUID id, UUID clientId, UUID caseId, String name, BigDecimal amount, BigDecimal vatRate, String period, LocalDate nextInvoiceOn) {}
        int n = 0;
        for (Fee f : db.list(Fee.class, "select id, client_id, case_id, name, amount, vat_rate, period, next_invoice_on from recurring_fees where active and next_invoice_on <= :t for no key update skip locked", "t", today)) {
            LocalDate next = f.nextInvoiceOn;
            while (!next.isAfter(today)) {
                draft(new InvoiceInput(f.clientId, f.caseId, "A", null, "TRANSFERENCIA", defaultIrpf(f.clientId), "Cuota periódica", List.of(new LineInput("HONORARIOS", f.name + " (" + Dates.es(next) + ")", BigDecimal.ONE, f.amount, null, f.vatRate)), null), null, null);
                next = switch (f.period) {
                    case "TRIMESTRAL" -> next.plusMonths(3);
                    case "ANUAL" -> next.plusYears(1);
                    default -> next.plusMonths(1);
                };
                n++;
            }
            db.run("update recurring_fees set next_invoice_on = :n where id = :id", "n", next, "id", f.id);
        }
        return n;
    }

    @Transactional
    public String issue(UUID id, LocalDate date) {
        Auth.require("billing.issue");
        Invoice i = invoice(id);
        if (!"BORRADOR".equals(i.status)) throw ApiException.conflict("La factura ya está emitida");
        return issue(i, date == null ? LocalDate.now() : date);
    }

    private String issue(Invoice i, LocalDate date) {
        UUID org = Auth.user().orgId();
        // Un único emisor a la vez por despacho: numeración correlativa y cadena sin bifurcaciones.
        db.one(UUID.class, "select id from organizations where id = :o for no key update", "o", org);
        Templates.Letterhead o = templates.letterhead(org);
        if (o.taxId() == null) throw ApiException.invalid("Complete el NIF del despacho en Configuración antes de emitir facturas");
        Client c = db.one(Client.class, "select display_name, tax_id, address, nullif(concat_ws(' ', postal_code, city), '') place, kind from clients where id = :c", "c", i.clientId).orElseThrow();
        if (c.taxId == null) throw ApiException.invalid("Falta el NIF del cliente en su ficha");
        if (date.isAfter(LocalDate.now())) throw ApiException.field("issueDate", "La fecha de emisión no puede ser futura");
        LocalDate last = db.list(LocalDate.class, "select max(issue_date) from invoices where series = :s and year = :y", "s", i.series, "y", date.getYear()).stream().filter(java.util.Objects::nonNull).findFirst().orElse(null);
        if (last != null && date.isBefore(last)) throw ApiException.field("issueDate", "Ya hay facturas de la serie " + i.series + " con fecha " + Dates.es(last));
        int number = next("FACTURA:" + i.series, date.getYear());
        String full = i.series + date.getYear() + "/" + String.format("%04d", number);
        int days = db.one(Integer.class, "select invoice_due_days from organizations where id = :o", "o", org).orElse(30);
        LocalDate due = i.dueDate == null || i.dueDate.isBefore(date) ? date.plusDays(days) : i.dueDate;
        db.run("update invoices set status = 'EMITIDA', year = :y, number = :n, full_number = :f, issue_date = :d, due_date = :du, customer_name = :cn, customer_tax_id = :ct, customer_address = :ca, issuer_name = :in, issuer_tax_id = :it, issuer_address = :ia, issued_at = now(), issued_by = :me, version = version + 1, updated_at = now() where id = :id",
                "y", date.getYear(), "n", number, "f", full, "d", date, "du", due, "cn", c.displayName, "ct", c.taxId, "ca", join(c.address, c.place), "in", o.name(), "it", o.taxId(), "ia", join(o.address(), o.place()), "me", Access.me(), "id", i.id);
        String prev = db.one(String.class, "select hash from invoice_records order by seq desc limit 1").orElse("");
        OffsetDateTime at = OffsetDateTime.now(ZoneId.of("Europe/Madrid"));
        FiscalRecord r = new FiscalRecord(o.taxId(), full, date, i.type, i.vatAmount, i.subtotal.add(i.vatAmount), prev, at);
        db.run("insert into invoice_records (seq, invoice_id, record_type, payload, prev_hash, hash, generated_at) values ((select coalesce(max(seq), 0) + 1 from invoice_records), :i, 'ALTA', :p, :pr, :h, :g)", "i", i.id, "p", r.payload(), "pr", prev, "h", r.hash(), "g", at);
        audit.log("EMITIR", "FACTURA", i.id, "Factura " + full + " emitida por " + Money.eur(i.total));
        events.publishEvent(new es.folio.automation.PortalNews(i.clientId, "FACTURA", "Factura " + full, "/portal/economia", "factura-" + i.id));
        return full;
    }

    /** Rectificación íntegra por diferencias: importes en negativo y referencia a la original. */
    @Transactional
    public UUID rectify(UUID id, String reason, String type) {
        Auth.require("billing.issue");
        db.one(UUID.class, "select id from invoices where id = :id for no key update", "id", id);
        Invoice i = invoice(id);
        if (!"F1".equals(i.type) || "BORRADOR".equals(i.status) || "RECTIFICADA".equals(i.status)) throw ApiException.conflict("Esta factura no se puede rectificar");
        UUID r = db.insert("insert into invoices (series, type, client_id, case_id, irpf_rate, subtotal, vat_amount, irpf_amount, disbursements, total, payment_method, rectifies_id, rectification_reason, notes, created_by) values ('R', :t, :c, :k, :ir, :s, :v, :ia, :d, :to, :pm, :o, :re, :n, :me)",
                "t", type == null ? "R4" : type, "c", i.clientId, "k", i.caseId, "ir", i.irpfRate, "s", i.subtotal.negate(), "v", i.vatAmount.negate(), "ia", i.irpfAmount.negate(), "d", i.disbursements.negate(), "to", i.total.negate(), "pm", i.paymentMethod, "o", id, "re", reason, "n", "Rectifica la factura " + i.fullNumber + " de " + Dates.es(i.issueDate) + ". Motivo: " + reason, "me", Access.me());
        List<Money.Line> neg = invoiceLines(id).stream().map(l -> new Money.Line(l.kind, l.description, l.quantity, l.unitPrice.negate(), l.discountPct, l.vatRate, l.base.negate(), l.vat.negate())).toList();
        insertLines("invoice_lines (invoice_id", r, neg);
        String number = issue(invoice(r), LocalDate.now());
        db.run("update invoices set status = 'RECTIFICADA', version = version + 1 where id = :id", "id", id);
        release(id);
        audit.log("RECTIFICAR", "FACTURA", id, "Factura " + i.fullNumber + " rectificada por " + number + ". Motivo: " + reason);
        return r;
    }

    // ---------- Cobros ----------
    @Transactional
    public UUID pay(UUID invoiceId, PaymentInput in) {
        Auth.require("billing.write");
        return pay(invoiceId, in.amount, in.paidOn == null ? LocalDate.now() : in.paidOn, in.method, in.reference, in.idempotencyKey);
    }

    UUID pay(UUID invoiceId, BigDecimal amount, LocalDate on, String method, String reference, String key) {
        invoice(invoiceId);
        db.one(UUID.class, "select id from invoices where id = :id for no key update", "id", invoiceId);
        var same = db.one(UUID.class, "select id from payments where idempotency_key = :k", "k", key);
        if (same.isPresent()) return same.get();
        Invoice i = invoice(invoiceId);
        if (!"F1".equals(i.type) || !List.of("EMITIDA", "PARCIAL").contains(i.status)) throw ApiException.conflict("Esta factura no admite cobros");
        if (on.isAfter(LocalDate.now())) throw ApiException.field("paidOn", "La fecha de cobro no puede ser futura");
        BigDecimal pending = i.total.subtract(i.paidAmount);
        if (amount.compareTo(pending) > 0) throw ApiException.field("amount", "Supera el importe pendiente (" + Money.eur(pending) + ")");
        UUID id = db.insert("insert into payments (invoice_id, amount, paid_on, method, reference, idempotency_key) values (:i, :a, :d, :m, :r, :k)", "i", invoiceId, "a", amount, "d", on, "m", method, "r", reference, "k", key);
        db.run("update invoices set paid_amount = paid_amount + :a, status = case when paid_amount + :a >= total then 'PAGADA' else 'PARCIAL' end, version = version + 1, updated_at = now() where id = :id", "a", amount, "id", invoiceId);
        audit.log("COBRAR", "FACTURA", invoiceId, "Cobro de " + Money.eur(amount) + " en la factura " + i.fullNumber);
        return id;
    }

    /** Recalcula la cadena completa. Una diferencia indicaría manipulación fuera de la aplicación. */
    public Map<String, Object> verifyChain() {
        record Rec(long seq, String payload, String prevHash, String hash) {}
        String prev = "";
        List<Rec> all = db.list(Rec.class, "select seq, payload, prev_hash, hash from invoice_records order by seq");
        for (Rec r : all) {
            if (!r.prevHash.equals(prev) || !FiscalRecord.hash(r.payload).equals(r.hash) || !r.payload.contains("&Huella=" + prev + "&")) return Map.of("ok", false, "records", all.size(), "brokenAt", r.seq);
            prev = r.hash;
        }
        return Map.of("ok", true, "records", all.size());
    }

    // ---------- Documentos ----------
    private static String join(String a, String b) {
        return a == null ? b : b == null ? a : a + ", " + b;
    }

    private static Exporter.Table table(List<LineRow> lines) {
        return new Exporter.Table(List.of("Concepto", "Cantidad", "Precio", "Dto.", "IVA", "Importe"), lines.stream().map(l -> List.of(l.description + ("SUPLIDO".equals(l.kind) ? " (suplido)" : ""), Money.plain(l.quantity), Money.number(l.unitPrice), l.discountPct.signum() == 0 ? "" : Money.plain(l.discountPct) + " %", "SUPLIDO".equals(l.kind) ? "No sujeto" : Money.plain(l.vatRate) + " %", Money.number(l.base))).toList(), List.of(1, 2, 3, 4, 5));
    }

    private static List<List<String>> totals(List<LineRow> lines, BigDecimal irpfRate, BigDecimal subtotal, BigDecimal irpf, BigDecimal disbursements, BigDecimal total) {
        List<List<String>> t = new ArrayList<>();
        t.add(List.of("Base imponible", Money.eur(subtotal)));
        Money.totals(lines.stream().map(l -> new Money.Line(l.kind, l.description, l.quantity, l.unitPrice, l.discountPct, l.vatRate, l.base, l.vat)).toList(), irpfRate).vatGroups().forEach(g -> t.add(List.of("IVA " + Money.plain(g.rate()) + " % sobre " + Money.number(g.base()), Money.eur(g.vat()))));
        if (irpf.signum() != 0) t.add(List.of("Retención IRPF " + Money.plain(irpfRate) + " %", "−" + Money.eur(irpf)));
        if (disbursements.signum() != 0) t.add(List.of("Suplidos", Money.eur(disbursements)));
        t.add(List.of("Total", Money.eur(total)));
        return t;
    }

    public Exporter.Doc invoiceDocument(Invoice i) {
        List<LineRow> lines = invoiceLines(i.id);
        boolean draft = "BORRADOR".equals(i.status);
        Templates.Letterhead o = templates.letterhead(Auth.user().orgId());
        List<List<String>> facts = new ArrayList<>();
        facts.add(List.of("Fecha de emisión", draft ? "Sin emitir" : Dates.es(i.issueDate)));
        if (i.dueDate != null && "F1".equals(i.type)) facts.add(List.of("Vencimiento", Dates.es(i.dueDate)));
        if (i.caseReference != null) facts.add(List.of("Expediente", i.caseReference));
        if (i.rectifiesNumber != null) facts.add(List.of("Rectifica a", i.rectifiesNumber));
        List<String> notes = new ArrayList<>();
        if (i.notes != null && !i.notes.isBlank()) notes.add(i.notes);
        if ("F1".equals(i.type) && "TRANSFERENCIA".equals(i.paymentMethod) && o.iban() != null) notes.add("Pago por transferencia: " + o.iban());
        if (i.hash != null) notes.add("Registro interno encadenado: " + i.hash.substring(0, 16) + "…");
        List<String> issuer = draft ? templates.lines(o) : java.util.Arrays.asList(i.issuerName, "NIF " + i.issuerTaxId, i.issuerAddress);
        return new Exporter.Doc(draft ? "Borrador de factura" : ("F1".equals(i.type) ? "Factura " : "Factura rectificativa ") + i.fullNumber, issuer, draft ? List.of(i.clientName) : java.util.Arrays.asList(i.customerName, "NIF " + i.customerTaxId, i.customerAddress), facts, List.of(), List.of(table(lines)), totals(lines, i.irpfRate, i.subtotal, i.irpfAmount, i.disbursements, i.total), notes);
    }

    public Exporter.Doc budgetDocument(Budget b) {
        List<LineRow> lines = budgetLines(b.id);
        List<String> notes = new ArrayList<>();
        if (b.paymentTerms != null && !b.paymentTerms.isBlank()) notes.add("Forma de pago: " + b.paymentTerms);
        if (b.conditions != null && !b.conditions.isBlank()) notes.add(b.conditions);
        return new Exporter.Doc("Presupuesto " + b.number, templates.lines(templates.letterhead(Auth.user().orgId())), List.of(b.clientName), List.of(List.of("Asunto", b.title), List.of("Fecha", Dates.es(b.issueDate)), List.of("Válido hasta", Dates.es(b.validUntil))),
                b.description == null || b.description.isBlank() ? List.of() : List.of(b.description.split("\\R", -1)), List.of(table(lines)), totals(lines, b.irpfRate, b.subtotal, b.irpfAmount, b.disbursements, b.total), notes);
    }
}
