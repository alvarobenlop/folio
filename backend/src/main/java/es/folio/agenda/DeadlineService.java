package es.folio.agenda;

import es.folio.audit.Audit;
import es.folio.common.ApiException;
import es.folio.common.Dates;
import es.folio.common.Db;
import es.folio.common.Json;
import es.folio.common.Page;
import es.folio.security.Access;
import es.folio.security.Auth;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;

@Service
@RequiredArgsConstructor
public class DeadlineService {
    private final DeadlineRepository deadlines;
    private final Db db;
    private final Access access;
    private final Audit audit;
    private final Notifications notifications;

    public record CalcRequest(@NotNull(message = "Elija la regla") UUID ruleId, @NotNull(message = "Indique la fecha") LocalDate notifiedOn, DeadlineCalculator.Mode mode, @Min(value = 1, message = "Mínimo 1") @Max(value = 400, message = "Máximo 400") Integer quantity, String regionCode, UUID localCalendarId) {}
    public record Input(@NotNull(message = "Elija el expediente") UUID caseId, @NotBlank(message = "Indique el nombre") @Size(max = 250) String title, CalcRequest calculation, LocalDate dueOn, String court, UUID responsibleId, String notes, UUID sourceDocumentId, String origin, Integer version) {}
    public record RuleRow(UUID id, String code, String name, String jurisdiction, int quantity, String unit, boolean augustExcluded, boolean christmasExcluded, boolean weekendsExcluded, boolean graceNextDay, String legalBasis, String sourceUrl, String notes, LocalDate verifiedOn, boolean active, UUID orgId, LocalDate validFrom) {}
    public record Row(UUID id, UUID caseId, String caseReference, String caseTitle, String clientName, String areaColor, String title, LocalDate notifiedOn, LocalDate startsOn, LocalDate computedDueOn, LocalDate dueOn, Instant graceUntil, String court, String regionCode, UUID localCalendarId, UUID responsibleId, String responsibleName, String status, String origin, String notes,
                      UUID ruleId, String ruleName, UUID sourceDocumentId, JsonNode calculation, String confirmedByName, Instant confirmedAt, Instant completedAt, int version) {}
    record Holiday(LocalDate day, String name) {}
    record CalendarRow(UUID id, List<Integer> years, String scope) {}

    private static final String COLS = "d.*, k.reference case_reference, k.title case_title, c.display_name client_name, a.color area_color, u.full_name responsible_name, r.name rule_name, cu.full_name confirmed_by_name";
    private static final String FROM = "deadlines d join cases k on k.id = d.case_id join clients c on c.id = k.client_id join practice_areas a on a.id = k.area_id join users u on u.id = d.responsible_id left join deadline_rules r on r.id = d.rule_id left join users cu on cu.id = d.confirmed_by";

    public List<RuleRow> rules(boolean all) {
        return db.list(RuleRow.class, "select id, code, name, jurisdiction, quantity, unit, august_excluded, christmas_excluded, weekends_excluded, grace_next_day, legal_basis, source_url, notes, verified_on, active, org_id, (select max(l.valid_from) from legal_provisions l where l.law || ' ' || l.article = any(provisions)) valid_from from deadline_rules where active or :all order by jurisdiction, name", "all", all);
    }

    public record Provision(String law, String article, LocalDate validFrom, String amendedBy, String url, LocalDate consultedOn, String body) {}

    /** Texto literal de los preceptos que fundan la regla, el principal primero. */
    @Transactional(readOnly = true)
    public List<Provision> provisions(UUID rule) {
        rule(rule);
        return db.list(Provision.class, "select l.law, l.article, l.valid_from, l.amended_by, l.url, l.consulted_on, l.body from deadline_rules r join legal_provisions l on l.law || ' ' || l.article = any(r.provisions) where r.id = :id order by array_position(r.provisions, l.law || ' ' || l.article)", "id", rule);
    }

    @Transactional(readOnly = true)
    public Page<Row> list(UUID caseId, UUID responsible, String status, LocalDate from, LocalDate to, String q, int page, int size) {
        return db.query(COLS, FROM).where("d.deleted_at is null and k.deleted_at is null").where(Access.caseScope("k"), "me", Access.me()).eq("d.case_id = :c", "c", caseId).eq("d.responsible_id = :r", "r", responsible)
                .when("ACTIVOS".equals(status), "d.status in ('PROPUESTO','CONFIRMADO')").eq("d.status = :s", "s", "ACTIVOS".equals(status) ? null : status).eq("d.due_on >= :f", "f", from).eq("d.due_on <= :t", "t", to)
                .search("f_norm(d.title || ' ' || k.reference || ' ' || k.title || ' ' || c.display_name)", q).order(null, Map.of(), "case when d.status in ('PROPUESTO','CONFIRMADO') then 0 else 1 end, d.due_on, d.id").page(Row.class, page, size);
    }

    public Row get(UUID id) {
        return db.one(Row.class, "select " + COLS + " from " + FROM + " where d.id = :id and d.deleted_at is null and k.deleted_at is null and " + Access.caseScope("k"), "id", id, "me", Access.me()).orElseThrow(() -> ApiException.notFound("Plazo"));
    }

    // ---------- Cálculo ----------
    @Transactional(readOnly = true)
    public DeadlineCalculator.Result calculate(CalcRequest r) {
        RuleRow rule = rule(r.ruleId);
        String region = r.regionCode == null || r.regionCode.isBlank() ? db.one(String.class, "select region_code from organizations where id = :o", "o", Auth.user().orgId()).orElse("MD") : r.regionCode;
        return DeadlineCalculator.calculate(new DeadlineCalculator.Rule(rule.name, rule.jurisdiction, r.quantity == null ? rule.quantity : r.quantity, rule.unit, rule.augustExcluded, rule.christmasExcluded, rule.weekendsExcluded, rule.graceNextDay, rule.legalBasis),
                r.notifiedOn, r.mode == null ? DeadlineCalculator.Mode.DIRECTA : r.mode, calendar(region, r.localCalendarId));
    }

    private RuleRow rule(UUID id) {
        return rules(true).stream().filter(x -> x.id.equals(id)).findFirst().orElseThrow(() -> ApiException.field("ruleId", "Regla no válida"));
    }

    private DeadlineCalculator.Calendar calendar(String region, UUID local) {
        List<CalendarRow> cals = db.list(CalendarRow.class, "select id, years, scope from holiday_calendars where scope = 'NACIONAL' or scope = 'AUTONOMICO' and region_code = :r or id = :l and scope = 'LOCAL'", "r", region, "l", local);
        if (cals.stream().noneMatch(c -> c.scope.equals("AUTONOMICO"))) throw ApiException.field("regionCode", "Comunidad autónoma no válida");
        if (local != null && cals.stream().noneMatch(c -> c.scope.equals("LOCAL"))) throw ApiException.field("localCalendarId", "Calendario local no válido");
        Map<LocalDate, String> days = new HashMap<>();
        for (CalendarRow c : cals) db.list(Holiday.class, "select day, name from holidays where calendar_id = :c", "c", c.id).forEach(h -> days.put(h.day, h.name));
        Set<Integer> years = null;
        for (CalendarRow c : cals) {
            if (c.scope.equals("LOCAL")) continue;
            if (years == null) years = new HashSet<>(c.years);
            else years.retainAll(c.years);
        }
        return new DeadlineCalculator.Calendar(days, years == null ? Set.of() : years, local != null);
    }

    private Instant grace(LocalDate day) {
        String zone = db.one(String.class, "select timezone from organizations where id = :o", "o", Auth.user().orgId()).orElse("Europe/Madrid");
        return day == null ? null : day.atTime(15, 0).atZone(ZoneId.of(zone)).toInstant();
    }

    // ---------- Ciclo de vida ----------
    @Transactional
    public UUID create(Input in) {
        Auth.require("deadlines.write");
        access.requireCaseContent(in.caseId);
        Deadline d = new Deadline();
        d.setCaseId(in.caseId);
        d.setOrigin(in.origin != null ? in.origin : in.calculation != null ? "CALCULADORA" : "MANUAL");
        apply(in, d);
        deadlines.saveAndFlush(d);
        audit.log("CREAR", "PLAZO", d.getId(), "Plazo propuesto: " + d.getTitle() + ", vence el " + Dates.es(d.getDueOn()));
        return d.getId();
    }

    private void apply(Input in, Deadline d) {
        UUID responsible = in.responsibleId != null ? in.responsibleId : db.one(UUID.class, "select responsible_id from cases where id = :c", "c", d.getCaseId()).orElseThrow();
        access.requireStaff(responsible, "responsibleId");
        if (in.sourceDocumentId != null) access.requireDocument(in.sourceDocumentId);
        d.setTitle(in.title.trim());
        d.setResponsibleId(responsible);
        d.setCourt(in.court);
        d.setNotes(in.notes);
        d.setSourceDocumentId(in.sourceDocumentId);
        if (in.calculation == null) {
            if (in.dueOn == null) throw ApiException.field("dueOn", "Indique el vencimiento o calcúlelo con una regla");
            d.setRuleId(null);
            d.setComputedDueOn(null);
            d.setCalculation(null);
            d.setGraceUntil(null);
            d.setDueOn(in.dueOn);
            return;
        }
        // El servidor recalcula siempre: no confía en un vencimiento enviado desde el navegador.
        DeadlineCalculator.Result r = calculate(in.calculation);
        RuleRow rule = rule(in.calculation.ruleId);
        int quantity = in.calculation.quantity == null ? rule.quantity : in.calculation.quantity;
        d.setRuleId(rule.id);
        d.setNotifiedOn(r.notifiedOn());
        d.setStartsOn(r.startsOn());
        d.setQuantity(quantity);
        d.setUnit(rule.unit);
        d.setComputedDueOn(r.dueOn());
        d.setDueOn(in.dueOn == null ? r.dueOn() : in.dueOn);
        d.setGraceUntil(d.getDueOn().equals(r.dueOn()) ? grace(r.graceOn()) : null);
        d.setRegionCode(in.calculation.regionCode);
        d.setLocalCalendarId(in.calculation.localCalendarId);
        Map<String, Object> trace = new LinkedHashMap<>();
        trace.put("rule", rule.name);
        trace.put("legalBasis", rule.legalBasis);
        trace.put("ruleQuantity", rule.quantity);
        trace.put("quantity", quantity);
        trace.put("request", in.calculation);
        trace.put("result", r);
        if (!d.getDueOn().equals(r.dueOn())) trace.put("manualDueOn", d.getDueOn());
        d.setCalculation(Json.write(trace));
    }

    private Deadline load(UUID id, boolean open) {
        Auth.require("deadlines.write");
        Row row = get(id);
        access.requireCaseContent(row.caseId);
        Deadline d = deadlines.findById(id).orElseThrow(() -> ApiException.notFound("Plazo"));
        if (open && !List.of("PROPUESTO", "CONFIRMADO").contains(d.getStatus())) throw ApiException.conflict("Este plazo ya está cerrado");
        return d;
    }

    @Transactional
    public void update(UUID id, Input in) {
        Deadline d = load(id, true);
        d.expectVersion(in.version);
        Map<String, Object> before = Audit.snapshot(d);
        LocalDate due = d.getDueOn();
        apply(in, d);
        // Cambiar el vencimiento invalida la confirmación anterior.
        if (!due.equals(d.getDueOn()) && "CONFIRMADO".equals(d.getStatus())) {
            d.setStatus("PROPUESTO");
            d.setConfirmedBy(null);
            d.setConfirmedAt(null);
        }
        deadlines.flush();
        Map<String, Object> diff = Audit.diff(before, d);
        diff.remove("calculation");
        audit.log("MODIFICAR", "PLAZO", id, "Plazo " + d.getTitle(), diff);
    }

    /** La confirmación humana es obligatoria: ningún plazo calculado se da por bueno solo. */
    @Transactional
    public void confirm(UUID id) {
        Auth.require("deadlines.confirm");
        Deadline d = load(id, true);
        if ("CONFIRMADO".equals(d.getStatus())) return;
        d.setStatus("CONFIRMADO");
        d.setConfirmedBy(Access.me());
        d.setConfirmedAt(Instant.now());
        deadlines.flush();
        audit.log("CONFIRMAR", "PLAZO", id, d.getTitle() + ": vencimiento confirmado para el " + Dates.es(d.getDueOn()));
        if (!Access.me().equals(d.getResponsibleId())) notifications.send(d.getResponsibleId(), "PLAZO", "Plazo confirmado: " + d.getTitle(), "Vence el " + Dates.es(d.getDueOn()), "/expedientes/" + d.getCaseId() + "/plazos", "plazo-confirmado-" + id + "-" + d.getDueOn());
    }

    @Transactional
    public void complete(UUID id) {
        Deadline d = load(id, true);
        if (!"CONFIRMADO".equals(d.getStatus())) throw ApiException.conflict("Confirme el vencimiento antes de marcarlo como cumplido");
        d.setStatus("CUMPLIDO");
        d.setCompletedAt(Instant.now());
        d.setCompletedBy(Access.me());
        audit.log("CUMPLIR", "PLAZO", id, d.getTitle() + " cumplido");
    }

    @Transactional
    public void cancel(UUID id, String reason) {
        Deadline d = load(id, true);
        d.setStatus("CANCELADO");
        audit.log("CANCELAR", "PLAZO", id, d.getTitle() + " cancelado. Motivo: " + reason);
    }

    @Transactional
    public void delete(UUID id) {
        Deadline d = load(id, false);
        if (!"PROPUESTO".equals(d.getStatus())) throw ApiException.conflict("Un plazo confirmado no se elimina: cancélelo indicando el motivo");
        d.softDelete();
        audit.log("ELIMINAR", "PLAZO", id, d.getTitle() + " enviado a la papelera");
    }
}
