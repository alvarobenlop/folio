package es.folio;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class LeadsAndContactsIT extends IntegrationTest {
    @Test
    void potencialClienteSeSigueYSeConvierteUnaVez() {
        Actor a = actor(newOrg(), "ADMIN");
        UUID id = post(a, "/api/leads", obj("name", "Iván Lozano", "email", "ivan@correo.example", "status", "NUEVO", "source", "Web")).expect(200).id();
        post(a, "/api/leads", obj("name", "X", "status", "CONVERTIDO")).expect(422);
        put(a, "/api/leads/" + id, obj("name", "Iván Lozano", "status", "PRIMERA_CONSULTA", "estimatedValue", 900, "version", 0)).expect(200);
        put(a, "/api/leads/" + id, obj("name", "Iván", "status", "NUEVO", "version", 0)).expect(409);
        post(a, "/api/leads/" + id + "/events", obj("note", "Quiere cita")).expect(200);
        assertThat(get(a, "/api/leads/" + id + "/events").expect(200).json().size()).isEqualTo(2);
        assertThat(get(a, "/api/leads?q=ivan").expect(200).json().path("total").asInt()).isEqualTo(1);
        var client = obj("kind", "PERSONA_FISICA", "firstName", "Iván", "lastName", "Lozano");
        post(a, "/api/leads/" + id + "/convert", client).expect(200);
        post(a, "/api/leads/" + id + "/convert", client).expect(409);
        put(a, "/api/leads/" + id, obj("name", "Iván", "status", "NUEVO")).expect(409);
        UUID other = post(a, "/api/leads", obj("name", "Otra Persona", "status", "NUEVO")).expect(200).id();
        delete(a, "/api/leads/" + other).expect(200);
        get(actor(newOrg(), "ADMIN"), "/api/leads/" + id + "/events").expect(404);
        get(actor(a.org(), "COLABORADOR"), "/api/leads").expect(403);
    }

    @Test
    void contactosFichaYConflictoManual() {
        Actor a = actor(newOrg(), "ADMIN");
        UUID client = newClient(a, "Greta", "Salas");
        UUID contact = post(a, "/api/contacts", obj("clientId", client, "kind", "REPRESENTANTE", "name", "Procurador Luis Vega", "email", "luis@correo.example")).expect(200).id();
        put(a, "/api/contacts/" + contact, obj("clientId", client, "kind", "PROFESIONAL", "name", "Luis Vega", "version", 0)).expect(200);
        assertThat(get(a, "/api/contacts?clientId=" + client).expect(200).json().toString()).contains("Luis Vega");
        UUID kase = newCase(a, client, "Divorcio");
        newDocument(a, kase, "Convenio", "CONTRATO", "Texto del convenio");
        assertThat(get(a, "/api/clients/" + client + "/timeline").expect(200).json().size()).isPositive();
        var c = post(a, "/api/conflicts", obj("context", "CONSULTA", "subject", "Posible encargo", "terms", List.of(obj("role", "CONTRARIO", "name", "Greta Salas")))).expect(200);
        assertThat(c.str("status")).isEqualTo("PENDIENTE");
        assertThat(get(a, "/api/conflicts/" + c.id()).expect(200).json().path("matches").size()).isPositive();
        post(a, "/api/conflicts/" + c.id() + "/decision", obj("authorize", false, "notes", "")).expect(422);
        post(a, "/api/conflicts/" + c.id() + "/decision", obj("authorize", false, "notes", "Es clienta nuestra")).expect(200);
        post(a, "/api/conflicts/" + c.id() + "/decision", obj("authorize", true, "notes", "Cambio de idea")).expect(409);
        assertThat(get(a, "/api/conflicts").expect(200).json().toString()).contains("RECHAZADO");
        delete(a, "/api/contacts/" + contact).expect(200);
        delete(a, "/api/clients/" + client).expect(409);
    }
}
