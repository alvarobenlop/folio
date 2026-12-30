package es.folio.cases;

import es.folio.audit.Audit;
import es.folio.common.ApiException;
import es.folio.common.Db;
import es.folio.common.Page;
import es.folio.crm.ConflictService;
import es.folio.security.Access;
import es.folio.security.Auth;
import es.folio.security.Can;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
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

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
class CaseController {
    private final CaseService service;
    private final Db db;
    private final Access access;
    private final Audit audit;
    private final ConflictService conflicts;

    record StatusChange(@NotNull(message = "Elija el estado") UUID statusId, String note, boolean confirmed) {}
    record AreaInput(@NotBlank(message = "Indique el nombre") String name, @NotNull @Pattern(regexp = "#[0-9a-fA-F]{6}", message = "Color no válido") String color, boolean active) {}
    record StatusInput(@NotBlank(message = "Indique el nombre") String name, @NotNull @Pattern(regexp = "PREVIO|ABIERTO|CERRADO") String category, int position, boolean active) {}

    @GetMapping("/cases")
    @Can("cases.read")
    Page<CaseService.Row> list(@RequestParam(required = false) String q, @RequestParam(required = false) UUID clientId, @RequestParam(required = false) UUID areaId, @RequestParam(required = false) UUID statusId, @RequestParam(required = false) String category,
                               @RequestParam(required = false) UUID responsibleId, @RequestParam(required = false) String sort, @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "25") int size) {
        return service.list(q, clientId, areaId, statusId, category, responsibleId, sort, page, size);
    }

    @GetMapping("/cases/{id}")
    @Can("cases.read")
    Map<String, Object> get(@PathVariable UUID id) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("case", service.detail(id));
        m.put("team", service.team(id));
        m.put("parties", service.parties(id));
        m.put("counts", db.maps("""
                select (select count(*) from tasks t where t.case_id = :id and t.deleted_at is null and t.status not in ('COMPLETADA','CANCELADA')) open_tasks,
                       (select count(*) from deadlines d where d.case_id = :id and d.deleted_at is null and d.status in ('PROPUESTO','CONFIRMADO')) open_deadlines,
                       (select count(*) from documents d where d.case_id = :id and d.deleted_at is null) documents""", "id", id).getFirst());
        return m;
    }

    @PostMapping("/cases")
    @Can("cases.write")
    Map<String, Object> create(@Valid @RequestBody CaseService.Input in) {
        LegalCase c = service.create(in);
        return Map.of("id", c.getId(), "reference", c.getReference());
    }

    @PutMapping("/cases/{id}")
    @Can("cases.write")
    void update(@PathVariable UUID id, @Valid @RequestBody CaseService.Input in) {
        service.update(id, in);
    }

    @PostMapping("/cases/{id}/status")
    @Can("cases.write")
    void status(@PathVariable UUID id, @Valid @RequestBody StatusChange r) {
        service.changeStatus(id, r.statusId, r.note, r.confirmed);
    }

    @DeleteMapping("/cases/{id}")
    @Can("cases.delete")
    void delete(@PathVariable UUID id) {
        service.delete(id);
    }

    @GetMapping("/cases/{id}/status-history")
    @Can("cases.read")
    List<Map<String, Object>> history(@PathVariable UUID id) {
        access.requireCase(id);
        return db.maps("select h.from_status, h.to_status, h.note, h.changed_at, u.full_name changed_by from case_status_history h left join users u on u.id = h.changed_by where h.case_id = :id order by h.changed_at", "id", id);
    }

    /** Traza del expediente y de todo lo que cuelga de él. */
    @GetMapping("/cases/{id}/audit")
    @Can("cases.content")
    List<Map<String, Object>> caseAudit(@PathVariable UUID id) {
        access.requireCase(id);
        return db.maps("""
                select a.id, a.at, a.user_name, a.action, a.entity_type, a.summary, a.changes, a.origin from audit_log a where a.entity_id = :id or a.entity_id in (
                  select id from case_activities where case_id = :id union all select id from documents where case_id = :id union all select id from deadlines where case_id = :id union all select id from tasks where case_id = :id
                  union all select id from appointments where case_id = :id union all select id from budgets where case_id = :id and :money union all select id from invoices where case_id = :id and :money union all select id from ai_drafts where case_id = :id)
                order by a.at desc, a.id desc limit 200""", "id", id, "money", Auth.can("billing.read"));
    }

    // ---------- Partes ----------
    @PostMapping("/cases/{id}/parties")
    @Can("cases.write")
    @Transactional
    public Map<String, Object> addParty(@PathVariable UUID id, @Valid @RequestBody CaseService.Party p) {
        access.requireCaseContent(id);
        UUID party = service.addParty(id, p);
        audit.log("MODIFICAR", "EXPEDIENTE", id, "Nueva parte (" + p.kind().toLowerCase().replace('_', ' ') + "): " + p.name());
        Map<String, Object> out = new LinkedHashMap<>(Map.of("id", party));
        if (List.of("CONTRARIO", "CODEMANDADO").contains(p.kind())) {
            CaseService.Detail c = service.detail(id);
            out.put("conflict", conflicts.run("EXPEDIENTE", c.reference() + ": nueva parte " + p.name(), List.of(new ConflictService.Term(ConflictService.CONTRARIO, p.name(), p.taxId())), null));
        }
        return out;
    }

    @PutMapping("/cases/{id}/parties/{party}")
    @Can("cases.write")
    @Transactional
    public void updateParty(@PathVariable UUID id, @PathVariable UUID party, @Valid @RequestBody CaseService.Party p) {
        access.requireCaseContent(id);
        if (db.run("update case_parties set kind = :k, name = :n, tax_id = :t, email = :e, phone = :p, represents = :r, notes = :no where id = :id and case_id = :c",
                "k", p.kind(), "n", p.name().trim(), "t", es.folio.common.TaxId.normalize(p.taxId()), "e", p.email(), "p", p.phone(), "r", p.represents(), "no", p.notes(), "id", party, "c", id) == 0) throw ApiException.notFound("Parte");
        audit.log("MODIFICAR", "EXPEDIENTE", id, "Parte modificada: " + p.name());
    }

    @DeleteMapping("/cases/{id}/parties/{party}")
    @Can("cases.write")
    @Transactional
    public void removeParty(@PathVariable UUID id, @PathVariable UUID party) {
        access.requireCaseContent(id);
        String name = db.one(String.class, "delete from case_parties where id = :p and case_id = :c returning name", "p", party, "c", id).orElseThrow(() -> ApiException.notFound("Parte"));
        audit.log("MODIFICAR", "EXPEDIENTE", id, "Parte eliminada: " + name);
    }

    // ---------- Bitácora ----------
    @GetMapping("/cases/{id}/activities")
    @Can("cases.content")
    List<CaseService.Activity> activities(@PathVariable UUID id, @RequestParam(required = false) String type) {
        return service.activities(id, type, null, 300);
    }

    @PostMapping("/cases/{id}/activities")
    @Can("cases.content")
    Map<String, UUID> addActivity(@PathVariable UUID id, @Valid @RequestBody CaseService.ActivityInput in) {
        return Map.of("id", service.addActivity(id, in));
    }

    @PutMapping("/activities/{id}")
    @Can("cases.content")
    void updateActivity(@PathVariable UUID id, @Valid @RequestBody CaseService.ActivityInput in) {
        service.updateActivity(id, in);
    }

    @DeleteMapping("/activities/{id}")
    @Can("cases.content")
    void deleteActivity(@PathVariable UUID id) {
        service.deleteActivity(id);
    }

    // ---------- Catálogos configurables ----------
    @GetMapping("/catalogs")
    Map<String, Object> catalogs() {
        return Map.of("areas", db.maps("select id, name, color, position, active from practice_areas order by position, name"), "statuses", db.maps("select id, name, category, position, active from case_statuses order by position, name"),
                "taxes", db.maps("select kind, name, rate, is_default, legal_basis from tax_settings where current_date between valid_from and coalesce(valid_to, '9999-12-31') order by kind desc, rate desc"),
                "regions", db.maps("select region_code code, name from holiday_calendars where scope = 'AUTONOMICO' order by name"));
    }

    @PostMapping("/catalogs/areas")
    @Can("settings.manage")
    @Transactional
    public void addArea(@Valid @RequestBody AreaInput a) {
        db.run("insert into practice_areas (name, color, active, position) values (:n, :c, :a, (select coalesce(max(position), 0) + 1 from practice_areas))", "n", a.name.trim(), "c", a.color, "a", a.active);
        audit.log("CONFIGURACION", "DESPACHO", null, "Área jurídica añadida: " + a.name);
    }

    @PutMapping("/catalogs/areas/{id}")
    @Can("settings.manage")
    @Transactional
    public void editArea(@PathVariable UUID id, @Valid @RequestBody AreaInput a) {
        if (db.run("update practice_areas set name = :n, color = :c, active = :a where id = :id", "n", a.name.trim(), "c", a.color, "a", a.active, "id", id) == 0) throw ApiException.notFound("Área");
        audit.log("CONFIGURACION", "DESPACHO", null, "Área jurídica modificada: " + a.name);
    }

    @PostMapping("/catalogs/statuses")
    @Can("settings.manage")
    @Transactional
    public void addStatus(@Valid @RequestBody StatusInput s) {
        db.run("insert into case_statuses (name, category, position, active) values (:n, :c, :p, :a)", "n", s.name.trim(), "c", s.category, "p", s.position, "a", s.active);
        audit.log("CONFIGURACION", "DESPACHO", null, "Estado de expediente añadido: " + s.name);
    }

    @PutMapping("/catalogs/statuses/{id}")
    @Can("settings.manage")
    @Transactional
    public void editStatus(@PathVariable UUID id, @Valid @RequestBody StatusInput s) {
        if (db.run("update case_statuses set name = :n, category = :c, position = :p, active = :a where id = :id", "n", s.name.trim(), "c", s.category, "p", s.position, "a", s.active, "id", id) == 0) throw ApiException.notFound("Estado");
        audit.log("CONFIGURACION", "DESPACHO", null, "Estado de expediente modificado: " + s.name);
    }
}
