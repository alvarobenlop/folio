package es.folio;

import static org.assertj.core.api.Assertions.assertThat;

import es.folio.common.Json;
import es.folio.security.Totp;
import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.HttpCookie;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import tools.jackson.databind.JsonNode;

/** Acceso, CSRF y segundo factor contra el servidor real: sockets, cookies y cabeceras como en un navegador, sin MockMvc. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class RealServerIT extends IntegrationTest {
    @Value("${local.server.port}") int port;

    private record Reply(int status, JsonNode json, HttpResponse<String> raw) {}

    /** Un navegador: guarda sus cookies y repite el testigo CSRF en la cabecera. */
    private class Browser {
        final CookieManager jar = new CookieManager(null, CookiePolicy.ACCEPT_ALL);
        final HttpClient http = HttpClient.newBuilder().cookieHandler(jar).build();

        String cookie(String name) {
            return jar.getCookieStore().getCookies().stream().filter(c -> c.getName().equals(name)).map(HttpCookie::getValue).findFirst().orElse(null);
        }

        Reply send(String method, String path, Object body, String csrf) {
            var r = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).header("Content-Type", "application/json")
                    .method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(Json.write(body)));
            if (csrf != null) r.header("X-XSRF-TOKEN", csrf);
            try {
                HttpResponse<String> x = http.send(r.build(), HttpResponse.BodyHandlers.ofString());
                boolean json = x.headers().firstValue("Content-Type").orElse("").contains("json") && !x.body().isBlank();
                return new Reply(x.statusCode(), Json.read(json ? x.body() : "null"), x);
            } catch (java.io.IOException | InterruptedException e) {
                throw new IllegalStateException(e);
            }
        }

        Reply get(String path) {
            return send("GET", path, null, null);
        }

        Reply post(String path, Object body) {
            return send("POST", path, body, cookie("XSRF-TOKEN"));
        }

        Reply login(String mail, String password) {
            get("/api/auth/session");
            return post("/api/auth/login", Map.of("email", mail, "password", password));
        }
    }

    /** Nada de MockMvc aquí: su ayudante csrf() cambia el almacén de testigos del filtro compartido y el servidor dejaría de ser el de verdad. */
    @Override
    protected String login(String mail, String password) {
        Browser b = new Browser();
        return b.login(mail, password).status == 200 ? b.cookie("FOLIO_SESSION") : null;
    }

    private Browser open(Actor a) {
        Browser b = new Browser();
        assertThat(b.login(a.email(), PASSWORD).status).isEqualTo(200);
        return b;
    }

    @Test
    void lasCookiesYLasCabecerasProtegenLaSesion() {
        Actor a = actor(newOrg(), "ABOGADO");
        Browser b = new Browser();
        Reply r = b.login(a.email(), PASSWORD);
        String set = r.raw.headers().allValues("Set-Cookie").stream().filter(c -> c.startsWith("FOLIO_SESSION")).findFirst().orElseThrow();
        assertThat(set).contains("HttpOnly").contains("SameSite=").contains("Path=/");
        assertThat(r.raw.body()).doesNotContain(b.cookie("FOLIO_SESSION"));
        var h = b.get("/api/cases").raw.headers();
        assertThat(h.firstValue("X-Content-Type-Options")).contains("nosniff");
        assertThat(h.firstValue("Content-Security-Policy")).isPresent();
        assertThat(h.firstValue("Cross-Origin-Resource-Policy")).contains("same-origin");
        assertThat(h.firstValue("Cross-Origin-Opener-Policy")).contains("same-origin");
        assertThat(h.firstValue("Cache-Control").orElse("")).contains("no-store");
        assertThat(new Browser().get("/api/cases").status).isEqualTo(401);
    }

    @Test
    void todaEscrituraExigeUnTestigoCsrfValido() {
        Actor a = actor(newOrg(), "ADMIN");
        Browser b = new Browser();
        // Ni siquiera se puede iniciar sesión sin testigo.
        assertThat(b.send("POST", "/api/auth/login", Map.of("email", a.email(), "password", PASSWORD), null).status).isEqualTo(403);
        assertThat(b.login(a.email(), PASSWORD).status).isEqualTo(200);
        var body = obj("kind", "PERSONA_FISICA", "firstName", "Iria", "lastName", "Sotelo");
        for (String bad : java.util.Arrays.asList(null, "", "inventado", UUID.randomUUID().toString())) assertThat(b.send("POST", "/api/clients", body, bad).status).as("testigo " + bad).isEqualTo(403);
        // El testigo de otra visita tampoco vale: debe coincidir con la cookie propia.
        Browser other = open(actor(a.org(), "ABOGADO"));
        assertThat(b.send("POST", "/api/clients", body, other.cookie("XSRF-TOKEN")).status).isEqualTo(403);
        assertThat(b.get("/api/clients").json.path("total").asInt()).isZero();
        assertThat(b.post("/api/clients", body).status).isEqualTo(200);
        for (String method : List.of("PUT", "DELETE")) assertThat(b.send(method, "/api/cases/" + UUID.randomUUID(), method.equals("PUT") ? body : null, null).status).isEqualTo(403);
    }

    @Test
    void lecturasYEscriturasSimultaneasConElMismoTestigo() throws Exception {
        Actor a = actor(newOrg(), "ADMIN");
        Browser b = open(a);
        String token = b.cookie("XSRF-TOKEN");
        List<Future<Reply>> all = new ArrayList<>();
        try (var threads = Executors.newFixedThreadPool(16)) {
            for (int i = 0; i < 240; i++) {
                int n = i;
                all.add(threads.submit(() -> n % 3 == 0
                        ? b.send("POST", "/api/tasks", obj("title", "Tarea " + n, "assigneeId", a.id(), "priority", "MEDIA"), token)
                        : b.get(n % 3 == 1 ? "/api/cases" : "/api/dashboard")));
            }
        }
        for (Future<Reply> f : all) assertThat(f.get().status).as(f.get().raw.request().uri() + " " + f.get().raw.body()).isEqualTo(200);
        assertThat(b.get("/api/tasks").json.path("total").asInt()).isEqualTo(80);
        assertThat(b.cookie("XSRF-TOKEN")).as("el testigo no cambia a mitad de sesión").isEqualTo(token);
    }

    @Test
    void salirVolverAEntrarYReutilizarLoAntiguo() {
        Actor a = actor(newOrg(), "ADMIN");
        Browser b = open(a);
        String old = b.cookie("FOLIO_SESSION");
        assertThat(b.post("/api/auth/logout", null).status).isBetween(200, 204);
        assertThat(b.get("/api/cases").status).isEqualTo(401);
        assertThat(b.login(a.email(), PASSWORD).status).isEqualTo(200);
        assertThat(b.cookie("FOLIO_SESSION")).isNotEqualTo(old);
        assertThat(b.post("/api/clients", obj("kind", "PERSONA_FISICA", "firstName", "Tras volver")).status).isEqualTo(200);
        // La cookie robada antes de salir ya no abre nada.
        Browser thief = new Browser();
        HttpCookie c = new HttpCookie("FOLIO_SESSION", old);
        c.setPath("/");
        c.setVersion(0);
        thief.jar.getCookieStore().add(URI.create("http://localhost:" + port), c);
        assertThat(thief.get("/api/cases").status).isEqualTo(401);
    }

    @Test
    void sesionCaducadaInactivaOBajaDejanDeValerAlMomento() {
        UUID org = newOrg();
        for (String change : List.of("update sessions set expires_at = now() - interval '1 second' where user_id = :u", "update sessions set last_seen_at = now() - interval '30 days' where user_id = :u", "update memberships set active = false where user_id = :u")) {
            Actor a = actor(org, "ABOGADO");
            Browser b = open(a);
            assertThat(b.get("/api/cases").status).isEqualTo(200);
            tenants.asSystem(() -> db.run(change, "u", a.id()));
            assertThat(b.get("/api/cases").status).as(change).isEqualTo(401);
        }
    }

    @Test
    void credencialesMalasUsuarioInexistenteYBloqueoRespondenIgual() {
        Actor a = actor(newOrg(), "ABOGADO");
        Browser b = new Browser();
        Reply wrong = b.login(a.email(), "no-es-la-clave-1");
        Reply nobody = b.login("nadie@prueba.example", "no-es-la-clave-1");
        assertThat(wrong.status).isEqualTo(401);
        assertThat(nobody.json).isEqualTo(wrong.json);
        for (int i = 0; i < 4; i++) b.login(a.email(), "no-es-la-clave-1");
        assertThat(b.login(a.email(), PASSWORD).json).as("bloqueada aunque la clave sea buena").isEqualTo(wrong.json);
    }

    @Test
    void elSegundoFactorSeActivaVerificaYBloqueaLaFuerzaBruta() {
        Actor a = actor(newOrg(), "ABOGADO");
        Browser b = open(a);
        String secret = b.post("/api/auth/mfa/setup", obj()).json.path("secret").asString();
        // Preparar no es activar: hasta verificar un código, se entra sin segundo factor.
        assertThat(b.get("/api/auth/session").json.toString()).contains("\"mfaEnabled\":false");
        assertThat(new Browser().login(a.email(), PASSWORD).json.path("mfaRequired").asBoolean()).isFalse();
        assertThat(b.post("/api/auth/mfa/enable", Map.of("code", "12345")).status).isEqualTo(422);
        long step = System.currentTimeMillis() / 30_000;
        JsonNode codes = b.post("/api/auth/mfa/enable", Map.of("code", Totp.code(secret, step - 1))).json.path("recoveryCodes");
        assertThat(codes.size()).isEqualTo(8);
        // En la base de datos no queda ni el secreto ni los códigos legibles.
        String stored = tenants.asSystem(() -> db.one(String.class, "select mfa_secret_enc || array_to_string(recovery_codes, ',') from users where id = :u", "u", a.id()).orElseThrow());
        assertThat(stored).doesNotContain(secret).doesNotContain(codes.path(0).asString());

        Browser half = new Browser();
        assertThat(half.login(a.email(), PASSWORD).json.path("mfaRequired").asBoolean()).isTrue();
        for (String u : List.of("/api/cases", "/api/clients", "/api/auth/sessions", "/api/portal/home")) assertThat(half.get(u).status).as(u).isIn(401, 403);
        for (String u : List.of("/api/auth/mfa/disable", "/api/auth/password/change", "/api/auth/mfa/setup")) assertThat(half.post(u, Map.of("password", PASSWORD, "current", PASSWORD)).status).as(u).isIn(401, 403);
        String before = half.cookie("FOLIO_SESSION");
        assertThat(half.post("/api/auth/mfa", Map.of("code", Totp.code(secret, step))).status).isEqualTo(200);
        assertThat(half.cookie("FOLIO_SESSION")).as("la sesión cambia al completar el acceso").isNotEqualTo(before);
        assertThat(half.get("/api/cases").status).isEqualTo(200);

        // Repetir la contraseña no regala intentos: cinco códigos malos bloquean aunque se reparta entre varias sesiones.
        for (int i = 0; i < 5; i++) {
            Browser t = new Browser();
            t.login(a.email(), PASSWORD);
            assertThat(t.post("/api/auth/mfa", Map.of("code", "000000")).status).isEqualTo(422);
        }
        assertThat(new Browser().login(a.email(), PASSWORD).status).isEqualTo(401);
    }

    @Test
    void sinSesionNingunaRutaDevuelveDatos() {
        Browser b = new Browser();
        b.get("/api/auth/session");
        for (String u : List.of("/api/clients", "/api/cases", "/api/documents", "/api/invoices", "/api/tasks", "/api/agenda", "/api/deadlines", "/api/audit", "/api/users", "/api/ai/conversations", "/api/portal/home", "/api/exports", "/api/settings", "/api/search?q=a", "/api/files/abc"))
            assertThat(b.get(u).status).as(u).isEqualTo(401);
        assertThat(b.post("/mcp", Map.of("jsonrpc", "2.0", "id", 1, "method", "tools/list")).status).isEqualTo(401);
        assertThat(b.send("POST", "/webhooks/whatsapp/" + UUID.randomUUID(), Map.of(), null).status).isIn(401, 403, 404);
    }

    /** Nadie puede agotar la memoria: ni declarando un cuerpo enorme, ni mandándolo por trozos, ni disfrazándolo de archivo. */
    @Test
    void losCuerposEnormesSeRechazanAntesDeIdentificar() throws Exception {
        Browser b = new Browser();
        b.get("/api/auth/session");
        byte[] big = ("{\"email\":\"" + "a".repeat(3_000_000) + "\"}").getBytes(java.nio.charset.StandardCharsets.UTF_8);
        for (String path : List.of("/mcp", "/webhooks/whatsapp/" + UUID.randomUUID(), "/api/auth/login", "/api/clients")) {
            for (String type : List.of("application/json", "multipart/form-data; boundary=x")) {
                var declared = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).header("Content-Type", type).POST(HttpRequest.BodyPublishers.ofByteArray(big)).build();
                assertThat(status(b, declared)).as(path + " " + type).isIn(413, 0);
            }
            var chunked = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).header("Content-Type", "application/json").header("X-XSRF-TOKEN", b.cookie("XSRF-TOKEN"))
                    .POST(HttpRequest.BodyPublishers.ofInputStream(() -> new java.io.ByteArrayInputStream(big))).build();
            assertThat(status(b, chunked)).as(path + " por trozos").isIn(400, 401, 403, 413, 0);
        }
        // Un archivo grande sin sesión se rechaza sin guardarlo; el servidor sigue atendiendo.
        var upload = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/documents")).header("Content-Type", "multipart/form-data; boundary=x").header("X-XSRF-TOKEN", b.cookie("XSRF-TOKEN")).POST(HttpRequest.BodyPublishers.ofByteArray(big)).build();
        assertThat(status(b, upload)).isIn(401, 0);
        assertThat(new Browser().get("/api/auth/session").status).isEqualTo(200);
    }

    /** Lo encontró OWASP ZAP: un formulario de archivos roto o un parámetro sin nombre acababan en error 500. */
    @Test
    void unaPeticionMalFormadaEsUnErrorDeQuienLaEnvia() throws Exception {
        Browser b = open(actor(newOrg(), "ADMIN"));
        b.get("/api/auth/session");
        for (String path : List.of("/api/documents", "/api/imports?entity=CLIENTES", "/api/notices/import", "/api/invoices/reconcile")) {
            for (String type : List.of("multipart/form-data", "multipart/form-data; boundary=x")) {
                var r = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).header("Content-Type", type).header("X-XSRF-TOKEN", b.cookie("XSRF-TOKEN")).POST(HttpRequest.BodyPublishers.ofString("esto no es un formulario")).build();
                assertThat(status(b, r)).as(path + " " + type).isEqualTo(400);
            }
        }
        for (String path : List.of("/api/clients?=", "/api/search?q=x&=", "/api/leads?=&page=0")) assertThat(b.get(path).status).as(path).isEqualTo(400);
        assertThat(new Browser().get("/api/auth/session?=").status).isEqualTo(200);
    }

    /** 0: el servidor cortó la conexión mientras se enviaba, que también es un rechazo. */
    private static int status(Browser b, HttpRequest r) throws InterruptedException {
        try {
            return b.http.send(r, HttpResponse.BodyHandlers.discarding()).statusCode();
        } catch (java.io.IOException e) {
            return 0;
        }
    }
}
