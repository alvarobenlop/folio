package es.folio.automation;

import es.folio.audit.Audit;
import es.folio.common.ApiException;
import es.folio.common.Db;
import es.folio.common.Json;
import es.folio.security.Access;
import es.folio.security.Can;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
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
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/automations")
@Can("automations.manage")
@RequiredArgsConstructor
class AutomationController {
    private final Db db;
    private final Access access;
    private final Audit audit;

    record Condition(@NotBlank String field, String op, String value) {}
    record Input(@NotBlank(message = "Indique el nombre") String name, @NotBlank(message = "Elija el evento") String event, List<@Valid Condition> conditions, @NotEmpty(message = "Añada al menos una acción") List<Map<String, Object>> actions, boolean active, UUID ownerId) {}

    @GetMapping
    Map<String, Object> list() {
        return Map.of("events", AutomationEngine.EVENTS, "actions", AutomationEngine.ACTIONS, "rules", db.maps("""
                select r.id, r.name, r.event, r.conditions, r.actions, r.active, r.owner_id, u.full_name owner_name, r.created_at,
                (select count(*) from automation_executions x where x.rule_id = r.id and x.status = 'OK') as executions, (select max(created_at) from automation_executions x where x.rule_id = r.id) last_run
                from automation_rules r left join users u on u.id = r.owner_id order by r.name"""));
    }

    @GetMapping("/executions")
    List<Map<String, Object>> executions() {
        return db.maps("select x.id, r.name rule_name, r.event, x.status, x.detail, x.created_at from automation_executions x join automation_rules r on r.id = x.rule_id order by x.created_at desc limit 200");
    }

    private Object[] params(Input in, UUID id) {
        AutomationEngine.validate(in.event, in.actions);
        access.requireStaff(in.ownerId, "ownerId");
        for (Map<String, Object> a : in.actions) {
            if (!(a.get("assigneeId") instanceof String who) || who.isBlank()) continue;
            try {
                access.requireStaff(UUID.fromString(who), "actions");
            } catch (IllegalArgumentException e) {
                throw ApiException.field("actions", "La persona asignada no es válida");
            }
        }
        return new Object[] {"n", in.name.trim(), "e", in.event, "c", Json.write(in.conditions == null ? List.of() : in.conditions), "a", Json.write(in.actions), "ac", in.active, "o", in.ownerId, "id", id};
    }

    @PostMapping
    @Transactional
    public Map<String, UUID> create(@Valid @RequestBody Input in) {
        UUID id = db.insert("insert into automation_rules (name, event, conditions, actions, active, owner_id) values (:n, :e, :c::jsonb, :a::jsonb, :ac, :o)", params(in, null));
        audit.log("CREAR", "AUTOMATIZACION", id, "Automatización: " + in.name);
        return Map.of("id", id);
    }

    @PutMapping("/{id}")
    @Transactional
    public void update(@PathVariable UUID id, @Valid @RequestBody Input in) {
        if (db.run("update automation_rules set name = :n, event = :e, conditions = :c::jsonb, actions = :a::jsonb, active = :ac, owner_id = :o where id = :id", params(in, id)) == 0) throw ApiException.notFound("Automatización");
        audit.log("MODIFICAR", "AUTOMATIZACION", id, "Automatización: " + in.name + (in.active ? "" : " (desactivada)"));
    }

    @DeleteMapping("/{id}")
    @Transactional
    public void delete(@PathVariable UUID id) {
        String name = db.one(String.class, "delete from automation_rules where id = :id returning name", "id", id).orElseThrow(() -> ApiException.notFound("Automatización"));
        audit.log("ELIMINAR", "AUTOMATIZACION", id, "Automatización eliminada: " + name);
    }
}
