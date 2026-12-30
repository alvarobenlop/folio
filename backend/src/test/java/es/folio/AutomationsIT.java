package es.folio;

import static org.assertj.core.api.Assertions.assertThat;

import es.folio.automation.AutomationEngine;
import es.folio.automation.DomainEvent;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class AutomationsIT extends IntegrationTest {
    @Autowired private AutomationEngine engine;

    private static Map<String, Object> rule(String name, boolean active, Object... action) {
        return obj("name", name, "event", "CLIENTE_CREADO", "conditions", List.of(obj("field", "name", "op", "CONTIENE", "value", "vip")), "actions", List.of(obj(action)), "active", active);
    }

    private List<Map<String, Object>> runs(Actor a, UUID rule) {
        return tenants.inOrg(a.org(), a.id(), () -> db.maps("select status, detail from automation_executions where rule_id = :r order by created_at", "r", rule));
    }

    private DomainEvent event(Actor a, UUID client, String name, String occurrence) {
        return new DomainEvent("CLIENTE_CREADO", client, Map.of("clientId", client, "name", name, "responsibleId", a.id()), occurrence);
    }

    @Test
    void actuaUnaVezCumpleCondicionesYSePuedeDesactivar() {
        Actor a = actor(newOrg(), "ADMIN");
        UUID id = post(a, "/api/automations", rule("Bienvenida", true, "type", "CREAR_TAREA", "title", "Llamar a {{name}}")).expect(200).id();
        UUID c = newClient(a, "Berta", "Sanz");
        // El mismo hecho, repetido y a la vez, crea una sola tarea y un solo aviso.
        DomainEvent e = event(a, c, "Berta VIP", "alta");
        List.of(1, 2, 3, 4).parallelStream().forEach(x -> engine.handle(a.org(), e));
        engine.handle(a.org(), event(a, c, "Berta corriente", "otra"));
        assertThat(get(a, "/api/tasks?q=Llamar").json().path("total").asInt()).isEqualTo(1);
        assertThat(get(a, "/api/notifications").json().path("items").findValuesAsString("title").stream().filter(t -> t.contains("Llamar a Berta VIP"))).hasSize(1);
        assertThat(runs(a, id)).extracting(m -> m.get("status")).contains("OK", "OMITIDA").doesNotContain("ERROR", "EN_CURSO");
        await(() -> runs(a, id).size() == 3);
        long before = runs(a, id).size();
        put(a, "/api/automations/" + id, rule("Bienvenida", false, "type", "CREAR_TAREA", "title", "Llamar a {{name}}")).expect(200);
        engine.handle(a.org(), event(a, c, "Berta VIP", "tercera"));
        assertThat(runs(a, id)).hasSize((int) before);
    }

    /** Una regla rota no estropea la operación ni a las demás reglas, y su fallo queda en el historial. */
    @Test
    void unFalloQuedaRegistradoSinArrastrarAlResto() {
        Actor a = actor(newOrg(), "ADMIN");
        UUID broken = post(a, "/api/automations", rule("A rota", true, "type", "CREAR_TAREA", "title", "Nunca")).expect(200).id();
        UUID fine = post(a, "/api/automations", rule("B sana", true, "type", "CREAR_TAREA", "title", "Siempre")).expect(200).id();
        tenants.runInOrg(a.org(), a.id(), () -> db.run("update automation_rules set actions = '[{\"type\":\"INVENTADA\"}]'::jsonb where id = :r", "r", broken));
        UUID c = newClient(a, "Ciro", "Vega");
        engine.handle(a.org(), event(a, c, "Ciro vip", "alta"));
        assertThat(runs(a, broken)).anySatisfy(m -> assertThat(m.get("status")).isEqualTo("ERROR"));
        assertThat(runs(a, fine)).anySatisfy(m -> assertThat(m.get("status")).isEqualTo("OK"));
        assertThat(get(a, "/api/tasks?q=Siempre").json().path("total").asInt()).isEqualTo(1);
    }

    @Test
    void siLaPersonaElegidaSeVaLaTareaPasaAOtraActiva() {
        Actor a = actor(newOrg(), "ADMIN");
        Actor gone = actor(a.org(), "ABOGADO");
        UUID id = post(a, "/api/automations", rule("Relevo", true, "type", "CREAR_TAREA", "title", "Relevo de {{name}}", "assigneeId", gone.id().toString())).expect(200).id();
        UUID c = newClient(a, "Dora", "Lema");
        tenants.runInOrg(a.org(), a.id(), () -> db.run("update memberships set active = false where user_id = :u", "u", gone.id()));
        engine.handle(a.org(), new DomainEvent("CLIENTE_CREADO", c, Map.of("clientId", c, "name", "Dora vip", "responsibleId", gone.id()), "alta"));
        assertThat(tenants.inOrg(a.org(), a.id(), () -> db.list(UUID.class, "select assignee_id from tasks where title = 'Relevo de Dora vip'"))).containsExactly(a.id());
        assertThat(runs(a, id)).anySatisfy(m -> assertThat(String.valueOf(m.get("detail"))).contains("ya no está activa"));
        // Y una persona ya desactivada no se puede elegir.
        post(a, "/api/automations", rule("Tarde", true, "type", "CREAR_TAREA", "title", "x", "assigneeId", gone.id().toString())).expect(422);
    }

    @Test
    void soloQuienPuedeLasGestionaYSoloConPersonasDelDespacho() {
        Actor a = actor(newOrg(), "ADMIN");
        Actor stranger = actor(newOrg(), "ADMIN");
        post(a, "/api/automations", rule("Ajena", true, "type", "CREAR_TAREA", "title", "x", "assigneeId", stranger.id().toString())).expect(422);
        post(a, "/api/automations", rule("Rota", true, "type", "CREAR_TAREA", "title", "x", "assigneeId", "no-es-un-id")).expect(422);
        post(a, "/api/automations", rule("Desconocida", true, "type", "ENVIAR_CORREO", "title", "x")).expect(422);
        UUID id = post(a, "/api/automations", rule("Propia", true, "type", "NOTIFICAR", "title", "x", "assigneeId", a.id().toString())).expect(200).id();
        put(stranger, "/api/automations/" + id, rule("Robo", false, "type", "NOTIFICAR", "title", "x")).expect(404);
        delete(stranger, "/api/automations/" + id).expect(404);
        for (String role : List.of("ABOGADO", "COLABORADOR", "ADMINISTRACION")) get(actor(a.org(), role), "/api/automations").expect(403);
    }
}
