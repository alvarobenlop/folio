package es.folio;

import static org.assertj.core.api.Assertions.assertThat;

import es.folio.common.Json;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

/** Proveedores externos contra un servidor local que los imita: ninguna prueba sale a Internet. */
class ProvidersIT extends IntegrationTest {
    @BeforeEach
    void clean() {
        FakeModel.reset();
    }

    private static Map<String, Object> choice(String finish, Map<String, Object> message) {
        return Map.of("choices", List.of(Map.of("finish_reason", finish, "message", message)), "usage", Map.of("prompt_tokens", 10, "completion_tokens", 5));
    }

    @Test
    void openAiUsaHerramientasConPermisosYSeudonimos() {
        Actor a = actor(newOrg(), "ADMIN");
        put(a, "/api/ai/config", obj("provider", "OPENAI", "anonymize", true)).expect(200);
        UUID kase = newCase(a, newClient(a, "Berta", "Olmos"), "Herencia");
        String ref = get(a, "/api/cases/" + kase).json().path("case").path("reference").asString();
        FakeModel.raw(choice("tool_calls", Map.of("role", "assistant", "content", "", "tool_calls", List.of(
                Map.of("id", "c1", "type", "function", "function", Map.of("name", "consultar_expediente", "arguments", Json.write(Map.of("expediente", ref)))),
                Map.of("id", "c2", "type", "function", "function", Map.of("name", "consultar_expediente", "arguments", "{no es json"))))));
        FakeModel.raw(choice("stop", Map.of("role", "assistant", "content", "El asunto es de [CLIENTE_1].")));
        var r = post(a, "/api/ai/ask", obj("caseId", kase, "message", "¿Cómo va lo de Berta Olmos?")).expect(200);
        assertThat(r.json().toString()).contains("Berta Olmos");
        assertThat(FakeModel.RECEIVED).hasSize(2);
        assertThat(String.join("", FakeModel.RECEIVED)).doesNotContain("Berta Olmos").contains("argumentos no válidos").contains("modelo-de-prueba");
    }

    @Test
    void whatsAppEnviaTrasRevisarYSoloAceptaAvisosFirmados() throws Exception {
        Actor a = actor(newOrg(), "ADMIN");
        put(a, "/api/integrations/whatsapp", obj("enabled", true, "phoneNumberId", "123456789")).expect(422);
        var cfg = put(a, "/api/integrations/whatsapp", obj("enabled", true, "phoneNumberId", "123456789", "token", "t-ficticio", "appSecret", "s-ficticio", "verifyToken", "v-ficticio")).expect(200);
        assertThat(cfg.json().toString()).doesNotContain("ficticio");
        assertThat(get(a, "/api/integrations").expect(200).json().toString()).doesNotContain("ficticio");
        String hook = cfg.str("webhookUrl").replaceAll(".*/webhooks", "/webhooks");

        UUID client = post(a, "/api/clients", obj("kind", "PERSONA_FISICA", "firstName", "Celia", "lastName", "Ramos", "phone", "+34 611 222 333")).expect(200).id();
        assertThat(mvc.perform(MockMvcRequestBuilders.get(hook).param("hub.mode", "subscribe").param("hub.verify_token", "v-ficticio").param("hub.challenge", "abc123")).andReturn().getResponse().getContentAsString()).isEqualTo("abc123");
        assertThat(mvc.perform(MockMvcRequestBuilders.get(hook).param("hub.mode", "subscribe").param("hub.verify_token", "otro").param("hub.challenge", "abc123")).andReturn().getResponse().getStatus()).isEqualTo(403);

        var message = Map.of("id", "wamid.1", "from", "34611222333", "type", "text", "text", Map.of("body", "Allí estaré"));
        var value = Map.of("metadata", Map.of("phone_number_id", "123456789"), "messages", List.of(message));
        String body = Json.write(Map.of("entry", List.of(Map.of("changes", List.of(Map.of("value", value))))));
        assertThat(receive(hook, body, "sha256=00")).isEqualTo(403);
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec("s-ficticio".getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        String sign = "sha256=" + HexFormat.of().formatHex(mac.doFinal(body.getBytes(StandardCharsets.UTF_8)));
        assertThat(receive(hook, body, sign)).isEqualTo(200);
        assertThat(receive(hook, body, sign)).isEqualTo(200);
        var threads = get(a, "/api/threads?clientId=" + client).expect(200).json().path("items");
        assertThat(threads.size()).isEqualTo(1);
        String thread = threads.path(0).path("id").asString();
        assertThat(get(a, "/api/threads/" + thread).expect(200).json().path("messages").toString()).containsOnlyOnce("Allí estaré");

        // El cliente acaba de escribir: se puede responder, pero solo cuando alguien lo envía.
        UUID draft = post(a, "/api/threads/" + thread + "/messages", obj("body", "Le esperamos el martes")).expect(200).id();
        assertThat(FakeModel.RECEIVED).isEmpty();
        FakeModel.raw(Map.of("messages", List.of()));
        post(a, "/api/messages/" + draft + "/send", obj()).expect(200);
        assertThat(FakeModel.RECEIVED).hasSize(1);
        assertThat(FakeModel.RECEIVED.getFirst()).contains("34611222333", "Le esperamos el martes");
        // Fuera de esas 24 horas, Meta solo admite plantillas aprobadas.
        UUID cold = post(a, "/api/threads", obj("channel", "WHATSAPP", "clientId", post(a, "/api/clients", obj("kind", "PERSONA_FISICA", "firstName", "Nil", "lastName", "Ferrer", "phone", "611000999")).expect(200).id(), "subject", "Hola", "body", "Hola")).expect(200).id();
        post(a, "/api/messages/" + get(a, "/api/threads/" + cold).json().path("messages").path(0).path("id").asString() + "/send", obj()).expect(422);
    }

    private int receive(String hook, String body, String signature) throws Exception {
        return mvc.perform(MockMvcRequestBuilders.post(hook).contentType(MediaType.APPLICATION_JSON).header("X-Hub-Signature-256", signature).content(body)).andReturn().getResponse().getStatus();
    }

    @Test
    void elModoLocalResponsePorIntencionYSiempreConDatosReales() {
        Actor a = actor(newOrg(), "ADMIN");
        UUID kase = newCase(a, newClient(a, "Hugo", "Peral"), "Reclamación");
        String ref = get(a, "/api/cases/" + kase).json().path("case").path("reference").asString();
        int before = get(a, "/api/tasks").expect(200).json().path("total").asInt();
        for (String[] q : new String[][] {
                {"Crea una tarea urgente para llamar al procurador el viernes en " + ref, "preparado la tarea"}, {"crea una tarea", "Dígame qué hay que hacer"},
                {"Registra 90 minutos de estudio en " + ref, "registro de horas"}, {"registra 90 minutos", "Indique el expediente"}, {"Anota en " + ref + ": llamada con el cliente", ""},
                {"¿Qué plazos vencen esta semana?", ""}, {"¿Qué tareas hay?", ""}, {"¿Qué citas tengo en la agenda?", ""}, {"¿Qué facturas están impagadas?", ""},
                {"¿Cómo va el estado de " + ref + "?", "Hugo Peral"}, {"Busca el cliente Hugo", "Hugo Peral"}, {"Busca el expediente Reclamación", ref}, {"¿Qué dice la cláusula penal?", ""}}) {
            var r = post(a, "/api/ai/ask", obj("message", q[0])).expect(200);
            assertThat(r.json().toString()).as(q[0]).contains(q[1]);
        }
        assertThat(get(a, "/api/ai/actions?pending=true").expect(200).json().size()).isGreaterThanOrEqualTo(3);
        assertThat(get(a, "/api/tasks").expect(200).json().path("total").asInt()).isEqualTo(before);
        assertThat(FakeModel.RECEIVED).isEmpty();
    }

    /** Un fallo del proveedor nunca llega como error interno, no se insiste sin límite y queda registrado sin contenido. */
    @Test
    void losFallosDelProveedorSeExplicanYSeRegistran() {
        Actor a = actor(newOrg(), "ADMIN");
        put(a, "/api/ai/config", obj("provider", "OPENAI", "anonymize", true)).expect(200);
        var ask = obj("message", "Pregunta secreta de Hermenegildo");
        String down = "{\"error\":{\"message\":\"detalle interno\"}}";

        FakeModel.fail(503, down, null, 0);
        FakeModel.raw(choice("stop", Map.of("role", "assistant", "content", "Recuperado")));
        assertThat(post(a, "/api/ai/ask", ask).expect(200).str("text")).isEqualTo("Recuperado");
        assertThat(FakeModel.RECEIVED).as("reintenta un fallo pasajero").hasSize(2);

        FakeModel.reset();
        FakeModel.fail(429, down, "1", 0);
        FakeModel.raw(choice("stop", Map.of("role", "assistant", "content", "Tras esperar")));
        assertThat(post(a, "/api/ai/ask", ask).expect(200).str("text")).isEqualTo("Tras esperar");

        record Case(int status, String body, String retryAfter, long delay, int times, int expected, String code, int calls) {}
        for (Case c : List.of(new Case(500, down, null, 0, 3, 502, "IA_NO_DISPONIBLE", 3), new Case(429, down, "120", 0, 1, 429, null, 1), new Case(429, down, null, 0, 1, 429, null, 1),
                new Case(401, down, null, 0, 1, 502, "IA_MAL_CONFIGURADA", 1), new Case(200, "<html>mantenimiento</html>", null, 0, 1, 502, "IA_NO_DISPONIBLE", 1), new Case(200, down, null, 4500, 1, 502, "IA_NO_DISPONIBLE", 1))) {
            FakeModel.reset();
            for (int i = 0; i < c.times; i++) FakeModel.fail(c.status, c.body, c.retryAfter, c.delay);
            Res r = post(a, "/api/ai/ask", ask).expect(c.expected);
            if (c.code != null) assertThat(r.str("code")).as(c.toString()).isEqualTo(c.code);
            assertThat(r.json().toString()).as(c.toString()).doesNotContain("detalle interno", "clave-ficticia", "Exception");
            assertThat(FakeModel.RECEIVED).as(c.toString()).hasSize(c.calls);
        }
        FakeModel.reset();
        FakeModel.raw(choice("length", Map.of("role", "assistant", "content", "")));
        assertThat(post(a, "/api/ai/ask", ask).expect(502).str("code")).isEqualTo("IA_SIN_RESPUESTA");
        List<Map<String, Object>> log = tenants.inOrg(a.org(), a.id(), () -> db.maps("select status, error, action from ai_requests where status = 'ERROR'"));
        assertThat(log).hasSize(7);
        assertThat(log.toString()).doesNotContain("Hermenegildo", "detalle interno");
        assertThat(get(a, "/api/ai/conversations").expect(200).json().size()).as("solo las que tuvieron respuesta").isEqualTo(2);
    }

    /** Mientras se espera al proveedor no hay transacciones abiertas ni conexiones retenidas, y el resto del despacho sigue trabajando. */
    @Test
    void laEsperaAlProveedorNoRetieneLaBaseDeDatos() throws Exception {
        Actor a = actor(newOrg(), "ADMIN");
        put(a, "/api/ai/config", obj("provider", "OPENAI", "anonymize", true)).expect(200);
        for (int i = 0; i < 12; i++) FakeModel.fail(200, "{\"choices\":[{\"finish_reason\":\"stop\",\"message\":{\"role\":\"assistant\",\"content\":\"Listo\"}}]}", null, 1500);
        try (var threads = java.util.concurrent.Executors.newFixedThreadPool(12)) {
            var all = java.util.stream.IntStream.range(0, 12).mapToObj(i -> threads.submit(() -> post(a, "/api/ai/ask", obj("message", "Pregunta " + i)).status())).toList();
            await(() -> FakeModel.RECEIVED.size() == 12);
            assertThat(tenants.asSystem(() -> db.count("select count(*) from pg_stat_activity where usename = current_user and state = 'idle in transaction'"))).isZero();
            long start = System.nanoTime();
            get(a, "/api/cases").expect(200);
            assertThat((System.nanoTime() - start) / 1_000_000).as("ms").isLessThan(1000);
            for (var f : all) assertThat(f.get()).isEqualTo(200);
        }
    }

    @Test
    void elTopeDiarioCortaElGastoPeroNoElModoLocal() {
        Actor a = actor(newOrg(), "ADMIN");
        put(a, "/api/ai/config", obj("provider", "OPENAI", "anonymize", true)).expect(200);
        FakeModel.raw(choice("stop", Map.of("role", "assistant", "content", "Vale")));
        post(a, "/api/ai/ask", obj("message", "Hola")).expect(200);
        tenants.runInOrg(a.org(), a.id(), () -> db.run("update ai_requests set input_tokens = 2000000 where provider = 'OPENAI'"));
        FakeModel.reset();
        assertThat(post(a, "/api/ai/ask", obj("message", "Hola")).expect(429).str("message")).contains("tope diario");
        assertThat(FakeModel.RECEIVED).isEmpty();
        put(a, "/api/ai/config", obj("provider", "LOCAL", "anonymize", true)).expect(200);
        post(a, "/api/ai/ask", obj("message", "¿Qué plazos tengo?")).expect(200);
    }

    /** Si el servicio de vectores falla, el documento se puede buscar igual, y nunca se comparan vectores de modelos distintos. */
    @Test
    void losVectoresSobrevivenAUnFalloDelProveedor() {
        Actor a = actor(newOrg(), "ADMIN");
        put(a, "/api/ai/config", obj("provider", "OPENAI", "anonymize", false)).expect(200);
        UUID kase = newCase(a, newClient(a, "Saúl", "Ortega Mir"), "Obra");
        FakeModel.fail(500, "{}", null, 0);
        FakeModel.fail(500, "{}", null, 0);
        FakeModel.fail(500, "{}", null, 0);
        UUID broken = newDocument(a, kase, "Contrato", "CONTRATO", "La penalización por retraso será de cincuenta euros diarios.");
        assertThat(textStatus(a, broken)).isEqualTo("COMPLETADO");
        double[] v = new double[256];
        v[0] = 1;
        FakeModel.raw(Map.of("data", List.of(Map.of("embedding", v))));
        UUID fine = newDocument(a, kase, "Anexo", "CONTRATO", "El plazo de garantía es de dos años desde la entrega.");
        assertThat(textStatus(a, fine)).isEqualTo("COMPLETADO");
        List<Map<String, Object>> models = tenants.inOrg(a.org(), a.id(), () -> db.maps("select document_id, embedding_model from document_chunks"));
        assertThat(models).hasSize(2).anySatisfy(m -> assertThat(m.toString()).contains(broken.toString(), "lexico-local-256")).anySatisfy(m -> assertThat(m.toString()).contains(fine.toString(), "text-embedding-3-small"));
        put(a, "/api/ai/config", obj("provider", "LOCAL", "anonymize", true)).expect(200);
        assertThat(post(a, "/api/ai/ask", obj("caseId", kase, "message", "¿Qué dice el contrato sobre la penalización por retraso?")).expect(200).json().path("sources").toString()).contains(broken.toString());
    }

    /** Un dato de cada clase, escrito de varias formas. Lo que nadie ha registrado y no sigue un patrón puede pasar: consta como límite. */
    @Test
    void laSeudonimizacionCubreCadaClaseDeDato() {
        Actor a = actor(newOrg(), "ADMIN");
        UUID client = post(a, "/api/clients", obj("kind", "PERSONA_JURIDICA", "legalName", "Hormigones Tajuña, S.L.", "taxId", "B12345674", "address", "Polígono Las Eras, nave 7")).expect(200).id();
        UUID kase = newCase(a, client, "Suministro");
        String text = String.join("\n", "Cliente: HORMIGONES TAJUÑA SL y hormigones tajuña, s.l.", "NIF 12345678-Z, NIE X1234567L y X-1234567-L, CIF B-12345674", "Correo ana.perez+obra@sub.correo.example",
                "Teléfonos 612345678, 612 34 56 78, +34 912 345 678", "IBAN ES9121000418450200051332 y ES91 2100 0418 4502 0005 1332", "Domicilio en C/ Mayor, 14 y Avda. de la Paz 3", "D.ª Purificación Lozano de la Hoz y don Iker Sanz",
                "DEMANDADA: Rosaura Belmonte Pina", "Polígono Las Eras, nave 7");
        Res r = post(a, "/api/ai/anonymize", obj("caseId", kase, "text", text)).expect(200);
        String out = r.str("text");
        assertThat(out).doesNotContainIgnoringCase("tajuña", "12345678", "1234567", "12345674", "ana.perez", "612", "912 345", "2100", "Mayor", "de la Paz", "Purificación", "Lozano", "Iker", "Rosaura", "Belmonte", "Las Eras");
        assertThat(out).contains("[CLIENTE_1]", "Correo [EMAIL_1]", "[IBAN_1]", "[DIRECCION_1]", "[PERSONA_1]");
        assertThat(post(a, "/api/ai/reidentify", obj("caseId", kase, "text", "[EMAIL_1] [FALSO_9] [NIF_99]")).expect(200).str("text")).isEqualTo("ana.perez+obra@sub.correo.example [FALSO_9] [NIF_99]");
        // Lo que no es un dato personal se conserva: importes, fechas, artículos y referencias.
        String keep = "El artículo 1124 del Código Civil, 12.500,00 euros, 15/03/2027 y autos 123/2026.";
        assertThat(post(a, "/api/ai/anonymize", obj("caseId", kase, "text", keep)).expect(200).str("text")).isEqualTo(keep);
    }
}
