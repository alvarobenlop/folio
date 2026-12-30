package es.folio;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Entradas hostiles: inyección, guiones, asignación masiva, rutas y textos hechos para agotar el servidor. */
class SecurityIT extends IntegrationTest {
    private static final List<String> SQL = List.of("' or '1'='1", "'; drop table clients; --", "%' union select password_hash from users --", "\\", "%_%", "\u0000x");

    @Test
    void lasBusquedasYLosOrdenesNoAdmitenSql() {
        Actor a = actor(newOrg(), "ADMIN");
        newClient(a, "Única", "Clienta");
        for (String q : SQL) {
            String e = java.net.URLEncoder.encode(q, StandardCharsets.UTF_8);
            for (String url : List.of("/api/clients?q=", "/api/cases?q=", "/api/documents?q=", "/api/tasks?q=", "/api/leads?q=", "/api/contacts?q=", "/api/audit?q=", "/api/clients?sort=", "/api/cases?sort=")) {
                Res r = get(a, url + e);
                assertThat(r.status()).as(url + q).isIn(200, 400, 422);
                assertThat(r.json().toString()).as(url + q).doesNotContain("$argon2", "$2a$", "{bcrypt}", "syntax error", "PSQLException");
            }
            assertThat(get(a, "/api/search?q=" + e).status()).as(q).isIn(200, 400, 422);
        }
        assertThat(get(a, "/api/clients").expect(200).json().path("total").asInt()).isEqualTo(1);
    }

    @Test
    void elHtmlDelUsuarioEsSoloTextoYLasCabecerasProtegen() throws Exception {
        Actor a = actor(newOrg(), "ADMIN");
        String xss = "<img src=x onerror=alert(1)>";
        UUID client = post(a, "/api/clients", obj("kind", "PERSONA_JURIDICA", "legalName", xss)).expect(200).id();
        Res r = get(a, "/api/clients/" + client).expect(200);
        assertThat(r.raw().getContentType()).startsWith("application/json");
        assertThat(r.raw().getHeader("Content-Security-Policy")).contains("default-src 'self'").doesNotContain("script-src 'unsafe");
        assertThat(r.raw().getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(r.raw().getHeader("Cache-Control")).contains("no-store");
    }

    @Test
    void unCaracterNuloSeRechazaSinErrorInterno() {
        Actor a = actor(newOrg(), "ADMIN");
        post(a, "/api/clients", obj("kind", "PERSONA_FISICA", "firstName", "Nu\0lo", "lastName", "Sanz")).expect(422);
        assertThat(get(a, "/api/clients").expect(200).json().path("total").asInt()).isZero();
    }

    @Test
    void lasFichasNoLlevanDatosInternos() {
        Actor a = actor(newOrg(), "ADMIN");
        UUID client = newClient(a, "Olalla", "Rey");
        for (String url : List.of("/api/clients/" + client, "/api/cases/" + newCase(a, client, "Asunto")))
            assertThat(get(a, url).expect(200).json().toString()).as(url).contains("Olalla").doesNotContain("orgId", "deletedBy", "deletedAt", a.org().toString());
    }

    @Test
    void losCamposQueNoTocanSeIgnoran() {
        Actor a = actor(newOrg(), "ADMIN");
        UUID foreign = newOrg();
        UUID id = post(a, "/api/clients", obj("kind", "PERSONA_FISICA", "firstName", "Ona", "lastName", "Vila", "orgId", foreign, "id", UUID.randomUUID(), "deletedAt", "2020-01-01T00:00:00Z")).expect(200).id();
        assertThat(get(a, "/api/clients/" + id).expect(200).str("id")).isEqualTo(id.toString());
        tenants.runInOrg(foreign, null, () -> assertThat(db.count("select count(*) from clients")).isZero());
    }

    @Test
    void losNombresDeArchivoNoEscapanNiInyectanCabeceras() {
        Actor a = actor(newOrg(), "ADMIN");
        UUID kase = newCase(a, newClient(a, "Teo", "Gil"), "Asunto");
        Res r = upload(a, "/api/documents", "file", "..\\..\\etc/pass\r\nSet-Cookie: x=1.pdf", pdf("Hola"), obj("name", "../../x\r\nSet-Cookie: y=1", "category", "OTRO", "visibility", "INTERNO", "tags", List.of(), "caseId", kase)).expect(200);
        String url = post(a, "/api/documents/" + r.id() + "/link", obj("inline", false)).expect(200).str("url");
        Res file = get(a, url.replaceFirst("^https?://[^/]+", "")).expect(200);
        assertThat(file.raw().getHeader("Set-Cookie")).isNull();
        assertThat(file.raw().getHeader("Content-Disposition")).startsWith("attachment").doesNotContain("\r", "\n", "/etc", "..\\");
    }

    @Test
    void losTextosHostilesNoAgotanElServidor() {
        Actor a = actor(newOrg(), "ADMIN");
        for (String s : List.of("a".repeat(199_000), "a.".repeat(99_000), "1 ".repeat(99_000), "Don Aaa ".repeat(24_000), "calle ".repeat(33_000), "a@".repeat(99_000), "6 ".repeat(99_000)))
            assertTimeoutPreemptively(Duration.ofSeconds(4), () -> as(a, s), s.substring(0, 6));
        UUID kase = newCase(a, newClient(a, "Teo", "Gil"), "Asunto");
        UUID doc = upload(a, "/api/documents", "file", "hostil.txt", ("plazo de " + "veinte ".repeat(120_000)).getBytes(StandardCharsets.UTF_8), obj("name", "hostil", "category", "OTRO", "visibility", "INTERNO", "tags", List.of(), "caseId", kase)).expect(200).id();
        long t = System.nanoTime();
        assertThat(textStatus(a, doc)).isNotNull();
        post(a, "/api/ai/documents/" + doc + "/analysis", obj());
        assertThat(Duration.ofNanos(System.nanoTime() - t)).isLessThan(Duration.ofSeconds(20));
    }

    private void as(Actor a, String text) {
        post(a, "/api/ai/anonymize", obj("text", text)).expect(200);
    }
}
