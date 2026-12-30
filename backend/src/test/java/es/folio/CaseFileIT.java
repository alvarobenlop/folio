package es.folio;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/** Vida de un expediente después de abrirlo: datos, estado, partes, bitácora y catálogos. */
class CaseFileIT extends IntegrationTest {
    private static UUID uuid(JsonNode n) {
        return UUID.fromString(n.asString());
    }

    private String status(Actor a, String category) {
        for (JsonNode s : get(a, "/api/catalogs").expect(200).json().path("statuses")) if (s.path("category").asString().equals(category)) return s.path("id").asString();
        throw new AssertionError("Sin estado " + category);
    }

    @Test
    void editarControlaVersionYClienteYDejaRastro() {
        Actor a = actor(newOrg(), "ADMIN");
        Actor helper = actor(a.org(), "COLABORADOR");
        UUID client = newClient(a, "Alma", "Pardo");
        UUID k = newCase(a, client, "Asunto inicial");
        var in = obj("title", "Asunto corregido", "clientId", client, "areaId", area(a), "responsibleId", a.id(), "collaboratorIds", List.of(helper.id()), "version", 0);
        get(helper, "/api/cases/" + k).expect(404);
        put(a, "/api/cases/" + k, in).expect(200);
        get(helper, "/api/cases/" + k).expect(200);
        assertThat(put(a, "/api/cases/" + k, in).expect(409).str("code")).isNotBlank();
        in.put("version", get(a, "/api/cases/" + k).json().path("case").path("version").asInt());
        in.put("clientId", newClient(a, "Otro", "Cliente"));
        assertThat(put(a, "/api/cases/" + k, in).expect(422).json().path("fields").has("clientId")).isTrue();
        assertThat(get(a, "/api/cases/" + k + "/audit").expect(200).raw().getContentAsByteArray()).asString(java.nio.charset.StandardCharsets.UTF_8).contains("Asunto corregido");
    }

    /** Las reglas de serie crean tareas al dar de alta; aquí se cuentan solo las propias. */
    private void withoutAutomations(Actor a) {
        tenants.runInOrg(a.org(), a.id(), () -> db.run("update automation_rules set active = false"));
    }

    @Test
    void cerrarYReabrirGuardaHistorialYFecha() {
        Actor a = actor(newOrg(), "ADMIN");
        withoutAutomations(a);
        UUID k = newCase(a, newClient(a, "Bruno", "Lago"), "Cierre");
        post(a, "/api/cases/" + k + "/status", obj("statusId", status(a, "CERRADO"), "note", "Sentencia firme")).expect(200);
        assertThat(get(a, "/api/cases/" + k).json().path("case").path("closedOn").isNull()).isFalse();
        post(a, "/api/cases/" + k + "/status", obj("statusId", status(a, "ABIERTO"))).expect(200);
        assertThat(get(a, "/api/cases/" + k).json().path("case").path("closedOn").isNull()).isTrue();
        assertThat(get(a, "/api/cases/" + k + "/status-history").expect(200).json().size()).isGreaterThanOrEqualTo(2);
        post(a, "/api/cases/" + k + "/status", obj("statusId", UUID.randomUUID())).expect(422);
    }

    @Test
    void cerrarConAsuntosAbiertosExigeConfirmarloYNoBorraNada() {
        Actor a = actor(newOrg(), "ADMIN");
        withoutAutomations(a);
        UUID client = newClient(a, "Eva", "Rincón");
        UUID k = newCase(a, client, "Con pendientes");
        String url = "/api/cases/" + k;
        post(a, "/api/tasks", obj("title", "Llamar al perito", "caseId", k, "assigneeId", a.id(), "priority", "ALTA")).expect(200);
        post(a, "/api/deadlines", obj("caseId", k, "title", "Contestar", "dueOn", java.time.LocalDate.now().plusDays(9), "responsibleId", a.id())).expect(200);
        UUID doc = newDocument(a, k, "Contrato", "CONTRATO", "Contrato de arrendamiento");
        String closed = status(a, "CERRADO");
        Res r = post(a, url + "/status", obj("statusId", closed)).expect(409);
        assertThat(r.str("code")).isEqualTo("PENDIENTES");
        assertThat(r.str("message")).contains("1 plazo sin cumplir").contains("1 tarea abierta");
        assertThat(get(a, url).json().path("case").path("statusCategory").asString()).isEqualTo("ABIERTO");
        post(a, url + "/status", obj("statusId", closed, "note", "Renuncia del cliente", "confirmed", true)).expect(200);
        assertThat(get(a, url + "/status-history").json().toString()).contains("Renuncia del cliente").contains("1 plazo sin cumplir");
        // Todo sigue en su sitio y localizable después de cerrar.
        assertThat(get(a, "/api/tasks?caseId=" + k).json().path("total").asInt()).isEqualTo(1);
        assertThat(get(a, "/api/deadlines?caseId=" + k).json().path("total").asInt()).isEqualTo(1);
        get(a, "/api/documents/" + doc).expect(200);
        assertThat(get(a, "/api/cases?q=pendientes").json().path("total").asInt()).isEqualTo(1);
    }

    @Test
    void partesConConflictoEditableYEliminable() {
        Actor a = actor(newOrg(), "ADMIN");
        newClient(a, "Carmen", "Valero Pons");
        UUID k = newCase(a, newClient(a, "David", "Mora"), "Partes");
        String url = "/api/cases/" + k + "/parties";
        Res r = post(a, url, obj("kind", "CONTRARIO", "name", "Carmen Valero Pons")).expect(200);
        assertThat(r.json().path("conflict").toString()).contains("Carmen Valero");
        UUID p = uuid(r.json().path("id"));
        put(a, url + "/" + p, obj("kind", "PERITO", "name", "Carmen Valero Pons", "email", "no-es-correo")).expect(422);
        put(a, url + "/" + p, obj("kind", "PERITO", "name", "Carmen V. Pons")).expect(200);
        assertThat(get(a, "/api/cases/" + k).json().path("parties").get(0).path("kind").asString()).isEqualTo("PERITO");
        put(a, url + "/" + UUID.randomUUID(), obj("kind", "PERITO", "name", "Nadie")).expect(404);
        delete(a, url + "/" + p).expect(200);
        delete(a, url + "/" + p).expect(404);
    }

    @Test
    void bitacoraSoloAdmiteDocumentosDelExpedienteYNoSeDuplica() {
        Actor a = actor(newOrg(), "ADMIN");
        UUID client = newClient(a, "Elsa", "Rivas");
        UUID k = newCase(a, client, "Bitácora");
        UUID other = newCase(a, client, "Otro asunto");
        UUID doc = newDocument(a, k, "acta.pdf", "OTRO", "Acta de la reunión");
        UUID foreign = newDocument(a, other, "ajeno.pdf", "OTRO", "Documento ajeno");
        String url = "/api/cases/" + k + "/activities";
        var in = obj("type", "REUNION", "title", "Reunión inicial", "documentIds", List.of(doc), "idempotencyKey", "una-sola-vez");
        UUID id = uuid(post(a, url, in).expect(200).json().path("id"));
        assertThat(uuid(post(a, url, in).expect(200).json().path("id"))).isEqualTo(id);
        put(a, "/api/activities/" + id, obj("type", "REUNION", "title", "Con anexo ajeno", "documentIds", List.of(foreign))).expect(422);
        put(a, "/api/activities/" + id, obj("type", "LLAMADA", "title", "Llamada inicial", "documentIds", List.of(doc), "visibility", "CLIENTE")).expect(200);
        JsonNode row = get(a, url + "?type=LLAMADA").expect(200).json().get(0);
        assertThat(row.path("title").asString()).isEqualTo("Llamada inicial");
        assertThat(row.path("documents").size()).isEqualTo(1);
        delete(a, "/api/activities/" + id).expect(200);
        put(a, "/api/activities/" + id, obj("type", "LLAMADA", "title", "Ya no existe")).expect(404);
    }

    @Test
    void catalogosPropiosDeCadaDespacho() {
        Actor a = actor(newOrg(), "ADMIN");
        Actor lawyer = actor(a.org(), "ABOGADO");
        Actor outsider = actor(newOrg(), "ADMIN");
        post(lawyer, "/api/catalogs/areas", obj("name", "Marítimo", "color", "#123456", "active", true)).expect(403);
        post(a, "/api/catalogs/areas", obj("name", "Marítimo", "color", "azul", "active", true)).expect(422);
        post(a, "/api/catalogs/areas", obj("name", "Marítimo", "color", "#123456", "active", true)).expect(200);
        post(a, "/api/catalogs/statuses", obj("name", "En apelación", "category", "ABIERTO", "position", 9, "active", true)).expect(200);
        JsonNode areas = get(a, "/api/catalogs").json().path("areas");
        UUID area = null;
        for (JsonNode x : areas) if (x.path("name").asString().equals("Marítimo")) area = uuid(x.path("id"));
        put(a, "/api/catalogs/areas/" + area, obj("name", "Derecho marítimo", "color", "#123456", "active", false)).expect(200);
        put(outsider, "/api/catalogs/areas/" + area, obj("name", "Intruso", "color", "#123456", "active", true)).expect(404);
        assertThat(get(outsider, "/api/catalogs").json().toString()).doesNotContain("marítimo");
    }

    @Test
    void enviarALaPapeleraLoOcultaATodos() {
        Actor a = actor(newOrg(), "ADMIN");
        UUID k = newCase(a, newClient(a, "Fina", "Gil"), "Papelera");
        delete(actor(a.org(), "ABOGADO"), "/api/cases/" + k).expect(403);
        delete(a, "/api/cases/" + k).expect(200);
        get(a, "/api/cases/" + k).expect(404);
        post(a, "/api/trash/EXPEDIENTE/" + k + "/restore", null).expect(200);
        get(a, "/api/cases/" + k).expect(200);
    }
}
