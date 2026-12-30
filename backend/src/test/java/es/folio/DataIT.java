package es.folio;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.zip.ZipInputStream;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

class DataIT extends IntegrationTest {
    private UUID importFile(Actor a, String entity, String csv) {
        return send(a, MockMvcRequestBuilders.multipart("/api/imports").file(new MockMultipartFile("file", "datos.csv", null, csv.getBytes(StandardCharsets.UTF_8))).param("entity", entity).with(SecurityMockMvcRequestPostProcessors.csrf())).expect(200).id();
    }

    private Map<String, String> mapping(Actor a, UUID job) {
        Map<String, String> m = new HashMap<>();
        get(a, "/api/imports/" + job).expect(200).json().path("job").path("mapping").properties().forEach(e -> m.put(e.getKey(), e.getValue().asString()));
        return m;
    }

    @Test
    void importarValidarConfirmarYDeshacer() {
        UUID org = newOrg();
        Actor a = actor(org, "ADMIN");
        post(a, "/api/clients", obj("kind", "PERSONA_FISICA", "firstName", "Ya", "lastName", "Existe", "taxId", "12345678Z")).expect(200);
        UUID opp = newCase(a, newClient(a, "Parte", "Actora"), "Pleito");
        post(a, "/api/cases/" + opp + "/parties", obj("kind", "CONTRARIO", "name", "Contrario Conocido")).expect(200);
        UUID job = importFile(a, "CLIENTES", "Nombre;Apellidos;DNI;Email;Teléfono\nAda;López Rey;;ada@correo.example;600000001\nBruno;Mal Nif;12345678A;;\nYa;Existe;12345678Z;;\nContrario;Conocido;;;\nConstrucciones Norte SL;;;info@norte.example;\n");
        Map<String, String> m = mapping(a, job);
        assertThat(m).containsEntry("nombre", "Nombre").containsEntry("nif", "DNI").containsEntry("telefono", "Teléfono");
        post(a, "/api/imports/" + job + "/confirm", null).expect(409);
        Res v = post(a, "/api/imports/" + job + "/validate", m).expect(200);
        assertThat(List.of(v.json().path("valid").asInt(), v.json().path("invalid").asInt(), v.json().path("duplicates").asInt())).containsExactly(2, 2, 1);
        assertThat(post(a, "/api/imports/" + job + "/confirm", null).expect(200).json().path("imported").asInt()).isEqualTo(2);
        post(a, "/api/imports/" + job + "/confirm", null).expect(409);
        var clients = get(a, "/api/clients?q=norte").expect(200).json();
        assertThat(clients.path("items").get(0).path("kind").asString()).isEqualTo("PERSONA_JURIDICA");
        // Lo que ya se usa no se borra al deshacer.
        UUID ada = UUID.fromString(get(a, "/api/clients?q=ada").json().path("items").get(0).path("id").asString());
        newCase(a, ada, "Asunto posterior");
        Res r = post(a, "/api/imports/" + job + "/revert", null).expect(200);
        assertThat(r.json().path("removed").asInt()).isEqualTo(1);
        assertThat(r.json().path("kept").asInt()).isEqualTo(1);
        assertThat(new String(get(a, "/api/imports/" + job + "/report").expect(200).raw().getContentAsByteArray(), StandardCharsets.UTF_8)).contains("NIF no válido", "Posible conflicto");
        get(actor(org, "ABOGADO"), "/api/imports").expect(403);
        get(actor(newOrg(), "ADMIN"), "/api/imports/" + job).expect(404);
    }

    @Test
    void importarExpedientesRespetandoLaReferencia() {
        Actor a = actor(newOrg(), "ADMIN");
        newClient(a, "Clara", "Soler");
        UUID job = importFile(a, "EXPEDIENTES", "Referencia;Asunto;Cliente;Área;Fecha apertura\nOLD-7;Desahucio;Clara Soler;Civil;12/03/2024\nOLD-8;Otro;Nadie;Civil;\n");
        Res v = post(a, "/api/imports/" + job + "/validate", mapping(a, job)).expect(200);
        assertThat(v.json().path("valid").asInt()).isEqualTo(1);
        post(a, "/api/imports/" + job + "/confirm", null).expect(200);
        var k = get(a, "/api/cases?q=OLD-7").expect(200).json().path("items").get(0);
        assertThat(k.path("openedOn").asString()).isEqualTo("2024-03-12");
        assertThat(post(a, "/api/imports/" + job + "/revert", null).expect(200).json().path("removed").asInt()).isEqualTo(1);
    }

    @Test
    void exportacionCompletaConDocumentosSoloDeSuDespacho() throws Exception {
        UUID org = newOrg();
        Actor a = actor(org, "ADMIN");
        Actor stranger = actor(newOrg(), "ADMIN");
        newClient(stranger, "Secreto", "Ajeno");
        UUID one = newClient(a, "=cmd", "Fórmula");
        UUID kase = newCase(a, one, "Exportable");
        UUID doc = newDocument(a, kase, "Prueba", "PRUEBA", "Texto de prueba");
        newClient(a, "Segundo", "Cliente");
        byte[] zip = get(a, "/api/exports/full").expect(200).raw().getContentAsByteArray();
        Map<String, String> files = new HashMap<>();
        try (ZipInputStream z = new ZipInputStream(new ByteArrayInputStream(zip))) {
            for (var e = z.getNextEntry(); e != null; e = z.getNextEntry()) files.put(e.getName(), new String(z.readAllBytes(), StandardCharsets.UTF_8));
        }
        assertThat(files.get("clientes.csv")).contains("Segundo Cliente", "'=cmd").doesNotContain("Ajeno");
        assertThat(files.keySet()).anyMatch(n -> n.startsWith("documentos/" + doc + "/"));
        assertThat(files.get("expedientes.csv")).contains(one.toString());
        assertThat(new String(get(a, "/api/exports/clientes").expect(200).raw().getContentAsByteArray(), StandardCharsets.UTF_8)).contains("Segundo");
        for (var k : get(a, "/api/exports").expect(200).json()) get(a, "/api/exports/" + k.asString()).expect(200);
        get(a, "/api/exports/full?clientId=" + one).expect(200);
        get(actor(org, "ABOGADO"), "/api/exports/full").expect(403);
        get(stranger, "/api/exports/full?clientId=" + one).expect(404);
    }

    @Test
    void papeleraRecuperarYBorrarDefinitivamente() {
        UUID org = newOrg();
        Actor a = actor(org, "ADMIN");
        UUID client = newClient(a, "Borrable", "Uno");
        UUID kase = newCase(a, client, "Con contenido");
        UUID doc = newDocument(a, kase, "Eliminable", "OTRO", "Texto");
        textStatus(a, doc);
        delete(a, "/api/documents/" + doc).expect(200);
        assertThat(get(a, "/api/trash").expect(200).json().path("items").toString()).contains("Eliminable");
        post(a, "/api/trash/DOCUMENTO/" + doc + "/restore", null).expect(200);
        get(a, "/api/documents/" + doc).expect(200);
        delete(a, "/api/documents/" + doc).expect(200);
        delete(a, "/api/cases/" + kase).expect(200);
        post(a, "/api/trash/DOCUMENTO/" + doc + "/restore", null).expect(409);
        // Conservación: un expediente con contenido no se borra antes de plazo.
        String name = get(a, "/api/trash?type=EXPEDIENTE").expect(200).json().path("items").get(0).path("name").asString();
        post(a, "/api/trash/EXPEDIENTE/" + kase + "/purge", obj("confirmation", "otra cosa")).expect(422);
        post(a, "/api/trash/EXPEDIENTE/" + kase + "/purge", obj("confirmation", name)).expect(409);
        tenants.runInOrg(org, a.id(), () -> db.run("update cases set opened_on = '2001-01-01', closed_on = '2002-01-01' where id = :k", "k", kase));
        post(a, "/api/trash/EXPEDIENTE/" + kase + "/purge", obj("confirmation", name)).expect(200);
        assertThat(tenants.inOrg(org, a.id(), () -> db.count("select (select count(*) from cases where id = :k) + (select count(*) from documents where id = :d) + (select count(*) from document_chunks where document_id = :d)", "k", kase, "d", doc))).isZero();
        delete(a, "/api/clients/" + client).expect(200);
        post(a, "/api/trash/CLIENTE/" + client + "/purge", obj("confirmation", "Borrable Uno")).expect(200);
        post(actor(org, "ABOGADO"), "/api/trash/CLIENTE/" + client + "/purge", obj("confirmation", "x")).expect(403);
        // La auditoría permanece.
        assertThat(tenants.inOrg(org, a.id(), () -> db.count("select count(*) from audit_log where action = 'ELIMINAR_DEFINITIVO'"))).isEqualTo(2);
    }

    @Test
    void elBuscadorRespetaElAlcance() {
        UUID org = newOrg();
        Actor a = actor(org, "ABOGADO");
        UUID kase = newCase(a, newClient(a, "Úrsula", "Benítez"), "Usucapión de finca");
        textStatus(a, newDocument(a, kase, "Escritura", "PRUEBA", "Finca registral numero 4455 en Alcobendas"));
        assertThat(get(a, "/api/search?q=usucapion").expect(200).json().toString()).contains("EXPEDIENTE");
        assertThat(get(a, "/api/search?q=ursula").expect(200).json().toString()).contains("CLIENTE");
        assertThat(get(a, "/api/search?q=alcobendas").expect(200).json().toString()).contains("DOCUMENTO");
        assertThat(get(actor(org, "ABOGADO"), "/api/search?q=usucapion").expect(200).json().size()).isZero();
        assertThat(get(actor(newOrg(), "ADMIN"), "/api/search?q=ursula").expect(200).json().size()).isZero();
        for (String role : List.of("ADMIN", "ADMINISTRACION", "COLABORADOR")) get(actor(org, role), "/api/search?q=50%25_%27%22").expect(200);
    }

    @Test
    void elBuscadorEncuentraActuacionesYMensajesYSePuedeAcotar() {
        UUID org = newOrg();
        Actor a = actor(org, "ABOGADO"), other = actor(org, "ABOGADO");
        UUID client = newClient(a, "Fermina", "Ozaeta"), kase = newCase(a, client, "Deslinde");
        post(a, "/api/cases/" + kase + "/activities", obj("type", "LLAMADA", "title", "Llamada al topógrafo")).expect(200);
        UUID thread = post(a, "/api/threads", obj("channel", "EMAIL", "clientId", client, "caseId", kase, "subject", "Visita")).expect(200).id();
        post(a, "/api/threads/" + thread + "/messages", obj("body", "El topógrafo irá el jueves.")).expect(200);
        post(a, "/api/tasks", obj("title", "Pagar al topógrafo", "caseId", kase)).expect(200);

        assertThat(get(a, "/api/search?q=topografo").expect(200).json().findValuesAsString("type")).containsExactlyInAnyOrder("ACTUACION", "COMUNICACION", "TAREA");
        assertThat(get(a, "/api/search?q=topografo&type=ACTUACION").expect(200).json().findValuesAsString("type")).containsExactly("ACTUACION");
        assertThat(get(a, "/api/search?q=topografo&type=INVENTADO").expect(200).json().size()).isZero();
        assertThat(get(other, "/api/search?q=topografo").expect(200).json().size()).as("asunto de otra persona").isZero();
        assertThat(get(actor(newOrg(), "ADMIN"), "/api/search?q=topografo").expect(200).json().size()).as("otro despacho").isZero();

        String today = LocalDate.now().toString(), before = LocalDate.now().minusDays(1).toString();
        assertThat(get(a, "/api/threads?clientId=" + client + "&from=" + today + "&to=" + today).expect(200).json().path("total").asInt()).isEqualTo(1);
        assertThat(get(a, "/api/threads?to=" + before).expect(200).json().path("total").asInt()).isZero();
        // Las automatizaciones añaden sus propias tareas: se comprueba la escrita aquí.
        assertThat(get(a, "/api/tasks?clientId=" + client).expect(200).json().toString()).contains("Pagar al topógrafo");
        assertThat(get(a, "/api/tasks?clientId=" + newClient(a, "Otro", "Cliente")).expect(200).json().toString()).doesNotContain("Pagar al topógrafo");
    }
}
