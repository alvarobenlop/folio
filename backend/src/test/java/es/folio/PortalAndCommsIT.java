package es.folio;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import es.folio.common.Json;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessException;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

class PortalAndCommsIT extends IntegrationTest {
    private UUID portalCase(Actor a, UUID client, String title, boolean visible) {
        return post(a, "/api/cases", obj("title", title, "clientId", client, "areaId", area(a), "responsibleId", a.id(), "portalVisible", visible, "notes", "NOTA INTERNA")).expect(200).id();
    }

    @Test
    void elPortalSoloMuestraLoAutorizado() {
        UUID org = newOrg();
        Actor a = actor(org, "ABOGADO");
        UUID client = newClient(a, "Teresa", "Campos Ruiz");
        UUID other = newClient(a, "Víctor", "Salas Pons");
        UUID kase = portalCase(a, client, "Divorcio", true);
        UUID hidden = portalCase(a, client, "Asunto reservado", false);
        UUID foreign = portalCase(a, other, "Asunto de otro cliente", true);
        UUID doc = newDocument(a, kase, "Convenio", "ESCRITO", "Convenio regulador.");
        UUID secret = newDocument(a, kase, "Estrategia", "ESCRITO", "Nota interna.");
        post(a, "/api/cases/" + kase + "/activities", obj("type", "LLAMADA", "title", "Llamada interna")).expect(200);
        post(a, "/api/cases/" + kase + "/activities", obj("type", "GESTION", "title", "Demanda admitida", "visibility", "CLIENTE")).expect(200);
        Actor p = actor(org, "CLIENTE", client);
        post(a, "/api/documents/" + doc + "/share", obj("value", true)).expect(200);

        String home = get(p, "/api/portal/home").expect(200).json().toString();
        assertThat(home).contains("Divorcio", "Demanda admitida", "Convenio").doesNotContain("reservado", "otro cliente", "Llamada interna", "Estrategia", "NOTA INTERNA");
        get(p, "/api/portal/cases/" + kase).expect(200);
        get(p, "/api/portal/cases/" + hidden).expect(404);
        get(p, "/api/portal/cases/" + foreign).expect(404);
        // Descarga real del compartido; el interno no existe para el cliente.
        String url = post(p, "/api/portal/documents/" + doc + "/link", obj("inline", true)).expect(200).str("url");
        assertThat(get(p, url).expect(200).raw().getContentAsByteArray()).startsWith('%', 'P', 'D', 'F');
        post(p, "/api/portal/documents/" + secret + "/link", obj("inline", true)).expect(404);
        // Al dejar de compartir, el enlace ya emitido deja de servir.
        post(a, "/api/documents/" + doc + "/share", obj("value", false)).expect(200);
        get(p, url).expect(404);
        for (String u : List.of("/api/clients", "/api/cases", "/api/documents", "/api/dashboard", "/api/search?q=di", "/api/threads", "/api/ai/status", "/api/trash", "/api/audit")) get(p, u).expect(403);
        get(a, "/api/portal/home").expect(403);
        // Cliente de otro despacho.
        Actor b = actor(newOrg(), "ABOGADO");
        get(actor(b.org(), "CLIENTE", newClient(b, "Zoe", "Mas")), "/api/portal/cases/" + kase).expect(404);

        // Subida del cliente: llega al abogado con aviso.
        UUID up = send(p, MockMvcRequestBuilders.multipart("/api/portal/documents").file(new MockMultipartFile("file", "Nómina.pdf", null, pdf("Nomina de enero"))).param("caseId", kase.toString()).with(SecurityMockMvcRequestPostProcessors.csrf())).expect(200).id();
        assertThat(get(a, "/api/documents/" + up).expect(200).json().path("document").path("source").asString()).isEqualTo("PORTAL");
        assertThat(get(a, "/api/notifications").expect(200).json().toString()).contains("ha enviado un documento");
        // Un cliente sin responsable asignado también puede escribir.
        tenants.runInOrg(a.org(), null, () -> db.run("update clients set responsible_id = null where id = :c", "c", client));
        post(p, "/api/portal/messages", obj("subject", "Sin responsable", "body", "¿Hay alguien?")).expect(200);
        assertThat(get(p, "/api/portal/notifications").expect(200).json().toString()).contains("Nuevo documento: Convenio");
    }

    @Test
    void elClienteAceptaPresupuestoFirmaYDescargaFactura() {
        UUID org = newOrg();
        Actor a = actor(org, "ABOGADO");
        UUID client = post(a, "/api/clients", obj("kind", "PERSONA_FISICA", "firstName", "Hugo", "lastName", "Marín", "taxId", "12345678Z")).expect(200).id();
        UUID stranger = newClient(a, "Otro", "Cliente");
        UUID kase = portalCase(a, client, "Contrato de obra", true);
        Actor p = actor(org, "CLIENTE", client);
        Actor q = actor(org, "CLIENTE", stranger);
        UUID budget = post(a, "/api/budgets", obj("clientId", client, "caseId", kase, "title", "Honorarios", "lines", List.of(obj("kind", "HONORARIOS", "description", "Asesoramiento", "quantity", 1, "unitPrice", 500, "vatRate", 21)))).expect(200).id();
        assertThat(get(p, "/api/portal/economy").expect(200).json().path("budgets").size()).isZero();
        post(a, "/api/budgets/" + budget + "/send", null).expect(200);
        post(q, "/api/portal/budgets/" + budget + "/decision", obj("accept", true, "name", "Intruso Total")).expect(404);
        get(q, "/api/portal/budgets/" + budget + "/pdf").expect(404);
        post(p, "/api/portal/budgets/" + budget + "/decision", obj("accept", true, "name", "Hugo Marín")).expect(200);
        get(p, "/api/portal/budgets/" + budget + "/pdf").expect(200);
        // La automatización prepara la hoja de encargo.
        UUID letter = await(() -> {
            var l = get(a, "/api/letters?caseId=" + kase).expect(200).json();
            return l.size() == 0 ? null : UUID.fromString(l.get(0).path("id").asString());
        });
        String body = get(a, "/api/letters?caseId=" + kase).json().get(0).path("body").asString().replaceAll("\\[PENDIENTE[^]]*]", "Dato completado");
        put(a, "/api/letters/" + letter, obj("title", "Hoja de encargo", "body", body)).expect(200);
        post(a, "/api/letters/" + letter + "/send", null).expect(200);
        post(q, "/api/portal/letters/" + letter + "/sign", obj("accept", true, "name", "Intruso Total")).expect(404);
        post(p, "/api/portal/letters/" + letter + "/sign", obj("accept", true, "name", "Hugo Marín")).expect(200);
        post(p, "/api/portal/letters/" + letter + "/sign", obj("accept", true, "name", "Hugo Marín")).expect(409);
        assertThat(get(p, "/api/portal/economy").expect(200).json().path("letters").get(0).path("status").asString()).isEqualTo("FIRMADA");
    }

    @Test
    void ningunMensajeDeIaSaleSinAprobacion() {
        UUID org = newOrg();
        Actor a = actor(org, "ABOGADO");
        UUID client = post(a, "/api/clients", obj("kind", "PERSONA_FISICA", "firstName", "Irene", "lastName", "Vega Luz", "email", "irene@correo.example")).expect(200).id();
        UUID kase = portalCase(a, client, "Alquiler", true);
        UUID thread = post(a, "/api/threads", obj("channel", "EMAIL", "subject", "Estado del asunto", "clientId", client, "caseId", kase)).expect(200).id();
        put(actor(org, "ADMIN"), "/api/ai/config", obj("provider", "ANTHROPIC", "anonymize", true)).expect(200);
        FakeModel.reset();
        FakeModel.text("Le informamos de que la demanda está preparada.");
        UUID m = post(a, "/api/threads/" + thread + "/suggest", obj("instructions", "Avisa de que la demanda está lista")).expect(200).id();
        var msg = get(a, "/api/threads/" + thread).expect(200).json().path("messages").get(0);
        assertThat(msg.path("status").asString()).isEqualTo("BORRADOR");
        assertThat(msg.path("aiGenerated").asBoolean()).isTrue();
        // El propio motor impide marcarlo como enviado sin aprobación.
        assertThrows(DataAccessException.class, () -> tenants.runInOrg(org, a.id(), () -> db.run("update messages set status = 'ENVIADO' where id = :m", "m", m)));
        Res sent = post(a, "/api/messages/" + m + "/send", null).expect(200);
        assertThat(sent.str("status")).isEqualTo("SIMULADO");
        assertThat(sent.str("approvedByName")).isNotBlank();
        post(a, "/api/messages/" + m + "/send", null).expect(409);
        // Un compañero sin acceso al expediente no ve la conversación.
        get(actor(org, "ABOGADO"), "/api/threads/" + thread).expect(404);
    }

    @Test
    void conversacionPorElPortal() {
        UUID org = newOrg();
        Actor a = actor(org, "ABOGADO");
        UUID client = newClient(a, "Álex", "Prieto");
        UUID kase = portalCase(a, client, "Consulta", true);
        Actor p = actor(org, "CLIENTE", client);
        UUID thread = post(p, "/api/portal/messages", obj("caseId", kase, "subject", "Duda", "body", "¿Cuándo es la vista?")).expect(200).id();
        assertThat(get(a, "/api/threads?awaiting=true").expect(200).json().path("total").asInt()).isEqualTo(1);
        post(a, "/api/threads/" + thread + "/messages", obj("body", "Nota para el equipo", "internal", true)).expect(200);
        UUID draft = post(a, "/api/threads/" + thread + "/messages", obj("body", "El día 14 a las 10.", "internal", false)).expect(200).id();
        assertThat(get(p, "/api/portal/threads/" + thread).expect(200).json().size()).isEqualTo(1);
        post(a, "/api/messages/" + draft + "/send", null).expect(200);
        assertThat(get(p, "/api/portal/threads/" + thread).expect(200).json().toString()).contains("día 14").doesNotContain("Nota para el equipo");
        get(actor(org, "CLIENTE", newClient(a, "Ajeno", "Total")), "/api/portal/threads/" + thread).expect(404);
    }

    @Test
    void whatsappVerificaLaFirmaDeMeta() throws Exception {
        UUID org = newOrg();
        Actor admin = actor(org, "ADMIN");
        post(admin, "/api/clients", obj("kind", "PERSONA_FISICA", "firstName", "Rosa", "lastName", "Gil", "phone", "600 111 222")).expect(200);
        put(actor(org, "ABOGADO"), "/api/integrations/whatsapp", obj("enabled", false)).expect(403);
        put(admin, "/api/integrations/whatsapp", obj("enabled", true, "phoneNumberId", "123456789")).expect(422);
        Res cfg = put(admin, "/api/integrations/whatsapp", obj("enabled", true, "phoneNumberId", "123456789", "token", "tok-ficticio", "appSecret", "secreto-ficticio", "verifyToken", "verificar")).expect(200);
        assertThat(get(admin, "/api/integrations").expect(200).json().toString()).doesNotContain("tok-ficticio", "secreto-ficticio");
        String path = java.net.URI.create(cfg.str("webhookUrl")).getPath();
        String body = Json.write(Map.of("entry", List.of(Map.of("changes", List.of(Map.of("value", Map.of("metadata", Map.of("phone_number_id", "123456789"), "messages", List.of(Map.of("id", "wamid.1", "from", "34600111222", "type", "text", "text", Map.of("body", "Hola, ¿hay novedades?"))))))))));
        assertThat(send(null, MockMvcRequestBuilders.post(path).contentType(MediaType.APPLICATION_JSON).content(body)).status()).isEqualTo(403);
        assertThat(send(null, MockMvcRequestBuilders.post(path).contentType(MediaType.APPLICATION_JSON).content(body).header("X-Hub-Signature-256", "sha256=00")).status()).isEqualTo(403);
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec("secreto-ficticio".getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        String sig = "sha256=" + HexFormat.of().formatHex(mac.doFinal(body.getBytes(StandardCharsets.UTF_8)));
        for (int i = 0; i < 2; i++) assertThat(send(null, MockMvcRequestBuilders.post(path).contentType(MediaType.APPLICATION_JSON).content(body).header("X-Hub-Signature-256", sig)).status()).isEqualTo(200);
        Res l = get(admin, "/api/threads?channel=WHATSAPP").expect(200);
        assertThat(l.json().path("total").asInt()).isEqualTo(1);
        assertThat(l.json().path("items").get(0).path("clientName").asString()).isEqualTo("Rosa Gil");
        assertThat(tenants.inOrg(org, admin.id(), () -> db.count("select count(*) from messages"))).isEqualTo(1);
    }
}
