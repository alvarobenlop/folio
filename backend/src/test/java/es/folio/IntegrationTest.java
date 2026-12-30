package es.folio;

import es.folio.common.Db;
import es.folio.common.Json;
import es.folio.identity.OrgProvisioner;
import es.folio.security.RateLimiter;
import es.folio.security.SessionFilter;
import es.folio.tenant.TenantRunner;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import jakarta.servlet.http.Cookie;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import tools.jackson.databind.JsonNode;

/** Base de integración: PostgreSQL real, rol restringido con RLS y peticiones HTTP completas. */
@SpringBootTest
@TestPropertySource(properties = {"folio.secret-key=MDEyMzQ1Njc4OTAxMjM0NTY3ODkwMTIzNDU2Nzg5MDE=", "folio.cookie-secure=false", "folio.scheduler-enabled=false", "folio.storage.path=target/test-files",
        "folio.mail.outbox=target/test-outbox", "folio.rate-limit-per-minute=100000", "folio.seed-demo=false", "management.server.port=-1", "folio.ocr.command=node,../tools/ocr/ocr.mjs"})
@AutoConfigureMockMvc(print = org.springframework.boot.webmvc.test.autoconfigure.MockMvcPrint.NONE)
public abstract class IntegrationTest {
    private static final EmbeddedPostgres PG = LocalPostgres.start(null, 0, Map.of());
    private static final AtomicInteger SEQ = new AtomicInteger();
    protected static final String PASSWORD = "clave-de-prueba-larga";
    private static String hash;

    @Autowired protected MockMvc mvc;
    @Autowired protected Db db;
    @Autowired protected TenantRunner tenants;
    @Autowired protected OrgProvisioner provisioner;
    @Autowired protected PasswordEncoder encoder;
    @Autowired protected RateLimiter limiter;

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry r) {
        LocalPostgres.properties(PG).forEach((k, v) -> r.add(k, () -> v));
        r.add("ANTHROPIC_BASE_URL", FakeModel::url);
        r.add("WHATSAPP_API_URL", FakeModel::url);
        r.add("folio.ai.openai-base-url", FakeModel::url);
        r.add("folio.ai.openai-key", () -> "clave-ficticia-de-prueba");
        r.add("folio.ai.openai-model", () -> "modelo-de-prueba");
        r.add("folio.ai.timeout-seconds", () -> 3);
        r.add("folio.ai.anthropic-key", () -> "clave-ficticia-de-prueba");
    }

    @BeforeEach
    void resetLimits() {
        limiter.reset();
    }

    /** Usuario con sesión abierta en un despacho. */
    protected record Actor(UUID org, UUID id, String email, String cookie) {}
    public record Res(int status, JsonNode json, MockHttpServletResponse raw) {
        public String str(String field) {
            return json.path(field).asString();
        }

        public UUID id() {
            return UUID.fromString(json.path("id").asString());
        }

        public Res expect(int s) {
            if (status != s) throw new AssertionError("Esperado " + s + ", recibido " + status + ": " + json);
            return this;
        }
    }

    protected UUID newOrg() {
        return provisioner.create("Despacho " + SEQ.incrementAndGet(), "Madrid", "MD");
    }

    protected Actor actor(UUID org, String role) {
        return actor(org, role, null);
    }

    protected Actor actor(UUID org, String role, UUID clientId) {
        if (hash == null) hash = encoder.encode(PASSWORD);
        String mail = role.toLowerCase() + SEQ.incrementAndGet() + "@prueba.example";
        UUID roleId = provisioner.role(org, role);
        UUID user = tenants.asSystem(() -> db.insert("insert into users (email, full_name, password_hash, email_verified_at) values (:m, :n, :h, now())", "m", mail, "n", role + " " + SEQ.get(), "h", hash));
        tenants.runInOrg(org, user, () -> db.run("insert into memberships (user_id, role_id, client_id, hourly_rate) values (:u, :r, :c, 100)", "u", user, "r", roleId, "c", clientId));
        return new Actor(org, user, mail, login(mail, PASSWORD));
    }

    protected String login(String mail, String password) {
        Res r = call(null, "POST", "/api/auth/login", Map.of("email", mail, "password", password));
        Cookie c = r.raw.getCookie(SessionFilter.COOKIE);
        return r.status == 200 && c != null ? c.getValue() : null;
    }

    protected Res get(Actor a, String url) {
        return call(a, "GET", url, null);
    }

    protected Res post(Actor a, String url, Object body) {
        return call(a, "POST", url, body);
    }

    protected Res put(Actor a, String url, Object body) {
        return call(a, "PUT", url, body);
    }

    protected Res delete(Actor a, String url) {
        return call(a, "DELETE", url, null);
    }

    protected Res call(Actor a, String method, String url, Object body) {
        var req = MockMvcRequestBuilders.request(HttpMethod.valueOf(method), java.net.URI.create(url.replace(" ", "%20"))).with(SecurityMockMvcRequestPostProcessors.csrf());
        if (body != null) req.contentType(MediaType.APPLICATION_JSON).content(Json.write(body));
        return send(a, req);
    }

    protected Res send(Actor a, org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder<?> req) {
        if (a != null && a.cookie != null) req.cookie(new Cookie(SessionFilter.COOKIE, a.cookie));
        try {
            MockHttpServletResponse r = mvc.perform(req).andReturn().getResponse();
            r.setCharacterEncoding("UTF-8");
            boolean json = r.getContentType() != null && r.getContentType().contains("json");
            return new Res(r.getStatus(), json ? Json.read(r.getContentAsString()) : Json.read("null"), r);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    // ---------- Datos mínimos ----------
    protected static Map<String, Object> obj(Object... kv) {
        Map<String, Object> m = new java.util.LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], kv[i + 1]);
        return m;
    }

    protected UUID newClient(Actor a, String first, String last) {
        return post(a, "/api/clients", obj("kind", "PERSONA_FISICA", "firstName", first, "lastName", last)).expect(200).id();
    }

    protected UUID newCase(Actor a, UUID client, String title) {
        return post(a, "/api/cases", obj("title", title, "clientId", client, "areaId", area(a), "responsibleId", a.id)).expect(200).id();
    }

    protected Res upload(Actor a, String url, String part, String name, byte[] content, Object meta) {
        var req = MockMvcRequestBuilders.multipart(url).file(new org.springframework.mock.web.MockMultipartFile(part, name, null, content)).with(SecurityMockMvcRequestPostProcessors.csrf());
        if (meta != null) ((org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder) req).file(new org.springframework.mock.web.MockMultipartFile("meta", null, "application/json", Json.write(meta).getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        return send(a, req);
    }

    protected UUID newDocument(Actor a, UUID caseId, String name, String category, String... lines) {
        return upload(a, "/api/documents", "file", name + ".pdf", pdf(lines), obj("name", name, "category", category, "caseId", caseId)).expect(200).id();
    }

    /** Espera a que la extracción en segundo plano termine. */
    protected String textStatus(Actor a, UUID document) {
        return await(() -> {
            String s = get(a, "/api/documents/" + document).expect(200).json().path("versions").get(0).path("textStatus").asString();
            return s.equals("PENDIENTE") || s.equals("PROCESANDO") ? null : s;
        });
    }

    protected static <T> T await(java.util.function.Supplier<T> check) {
        for (int i = 0; i < 300; i++) {
            T v = check.get();
            if (v != null && !Boolean.FALSE.equals(v)) return v;
            try {
                Thread.sleep(100);
            } catch (InterruptedException e) {
                throw new IllegalStateException(e);
            }
        }
        throw new AssertionError("No se cumplió la condición en 30 segundos");
    }

    protected static byte[] pdf(String... lines) {
        try (var d = new org.apache.pdfbox.pdmodel.PDDocument(); var out = new java.io.ByteArrayOutputStream()) {
            var page = new org.apache.pdfbox.pdmodel.PDPage();
            d.addPage(page);
            try (var c = new org.apache.pdfbox.pdmodel.PDPageContentStream(d, page)) {
                c.beginText();
                c.setFont(new org.apache.pdfbox.pdmodel.font.PDType1Font(org.apache.pdfbox.pdmodel.font.Standard14Fonts.FontName.HELVETICA), 11);
                c.setLeading(16);
                c.newLineAtOffset(50, 740);
                for (String l : lines) {
                    c.showText(l);
                    c.newLine();
                }
                c.endText();
            }
            d.save(out);
            return out.toByteArray();
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
    }

    protected String area(Actor a) {
        return get(a, "/api/catalogs").json.path("areas").get(0).path("id").asString();
    }
}
