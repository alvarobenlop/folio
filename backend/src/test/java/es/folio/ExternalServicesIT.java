package es.folio;

import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.HttpServer;
import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.util.ReflectionTestUtils;

/** Correo, antivirus y almacén S3 por sus protocolos de red, contra servidores mínimos de esta misma prueba. Nada sale del equipo. */
@TestPropertySource(properties = {"folio.mail.mode=smtp", "spring.mail.host=127.0.0.1", "SMTP_AUTH=false", "SMTP_STARTTLS=false", "folio.clamav.host=127.0.0.1",
        "folio.storage.type=s3", "folio.storage.s3-bucket=pruebas", "folio.storage.s3-access-key=ficticia", "folio.storage.s3-secret-key=ficticia"})
class ExternalServicesIT extends IntegrationTest {
    private static final BlockingQueue<String> MAILS = new LinkedBlockingQueue<>();
    private static volatile boolean reject;
    private static volatile String verdict;
    private static final Map<String, byte[]> OBJECTS = new ConcurrentHashMap<>();
    private static volatile boolean storageDown;

    private interface Talk {
        void with(Socket s) throws IOException;
    }

    private static int serve(Talk t) {
        try {
            ServerSocket server = new ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"));
            Thread.ofPlatform().daemon().start(() -> {
                while (true) {
                    try (Socket s = server.accept()) {
                        t.with(s);
                    } catch (IOException e) {
                        // El cliente ha colgado: se espera al siguiente.
                    }
                }
            });
            return server.getLocalPort();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void smtp(Socket s) throws IOException {
        BufferedReader in = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
        say(s, "220 prueba");
        for (String l = in.readLine(); l != null; l = in.readLine()) {
            if (l.startsWith("RCPT") && reject) say(s, "550 buzon desconocido");
            else if (l.equals("DATA")) {
                say(s, "354 adelante");
                StringBuilder b = new StringBuilder();
                for (String d = in.readLine(); !d.equals("."); d = in.readLine()) b.append(d).append('\n');
                MAILS.add(b.toString());
                say(s, "250 recibido");
            } else if (l.equals("QUIT")) {
                say(s, "221 adios");
                return;
            } else say(s, "250 de acuerdo");
        }
    }

    private static void clamd(Socket s) throws IOException {
        DataInputStream in = new DataInputStream(s.getInputStream());
        in.readNBytes("zINSTREAM\0".length());
        for (int n = in.readInt(); n > 0; n = in.readInt()) in.readNBytes(n);
        if (verdict != null) s.getOutputStream().write((verdict + "\0").getBytes(StandardCharsets.US_ASCII));
    }

    private static String s3() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/", x -> {
                String key = x.getRequestURI().getPath();
                byte[] body = unchunk(x.getRequestBody().readAllBytes(), x.getRequestHeaders().getFirst("x-amz-decoded-content-length"));
                int status = storageDown ? 503 : !String.valueOf(x.getRequestHeaders().getFirst("Authorization")).startsWith("AWS4-HMAC-SHA256") ? 403 : 200;
                byte[] out = new byte[0];
                if (status == 200) switch (x.getRequestMethod()) {
                    case "PUT" -> OBJECTS.put(key, body);
                    case "DELETE" -> OBJECTS.remove(key);
                    default -> out = OBJECTS.get(key);
                }
                if (out == null) status = 404;
                x.sendResponseHeaders(status, out == null || out.length == 0 ? -1 : out.length);
                if (out != null && out.length > 0) x.getResponseBody().write(out);
                x.close();
            });
            server.start();
            return "http://127.0.0.1:" + server.getAddress().getPort();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    /** El SDK firma el contenido por trozos («aws-chunked»): longitud en hexadecimal, firma y datos. */
    private static byte[] unchunk(byte[] raw, String decodedLength) {
        if (decodedLength == null) return raw;
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int at = 0;
        while (out.size() < Integer.parseInt(decodedLength)) {
            int end = at;
            while (raw[end] != '\r') end++;
            int size = Integer.parseInt(new String(raw, at, end - at, StandardCharsets.US_ASCII).split(";")[0], 16);
            out.write(raw, end + 2, size);
            at = end + 2 + size + 2;
        }
        return out.toByteArray();
    }

    private static void say(Socket s, String line) throws IOException {
        s.getOutputStream().write((line + "\r\n").getBytes(StandardCharsets.UTF_8));
    }

    @DynamicPropertySource
    static void servers(DynamicPropertyRegistry r) {
        r.add("folio.storage.s3-endpoint", ExternalServicesIT::s3);
        r.add("spring.mail.port", () -> serve(ExternalServicesIT::smtp));
        r.add("folio.clamav.port", () -> serve(ExternalServicesIT::clamd));
    }

    @BeforeEach
    void healthy() {
        MAILS.clear();
        reject = false;
        storageDown = false;
        OBJECTS.clear();
        verdict = "stream: OK";
    }

    @Test
    void elCorreoSaleConAdjuntosYUnRechazoSePuedeRepetir() throws Exception {
        Actor a = actor(newOrg(), "ADMIN");
        UUID client = post(a, "/api/clients", obj("kind", "PERSONA_FISICA", "firstName", "Berta", "lastName", "Olmos", "email", "berta@correo.example")).expect(200).id();
        UUID kase = newCase(a, client, "Herencia");
        UUID doc = upload(a, "/api/documents", "file", "nota.txt", "Texto del adjunto".getBytes(), obj("caseId", kase, "name", "nota", "category", "OTRO")).expect(200).id();
        UUID thread = post(a, "/api/threads", obj("channel", "EMAIL", "clientId", client, "caseId", kase, "subject", "Próxima reunión")).expect(200).id();
        UUID msg = post(a, "/api/threads/" + thread + "/messages", obj("body", "Le esperamos el martes.", "documentIds", List.of(doc))).expect(200).id();

        reject = true;
        assertThat(post(a, "/api/messages/" + msg + "/send", obj()).expect(200).str("status")).isEqualTo("ERROR");
        assertThat(MAILS).isEmpty();
        reject = false;
        assertThat(post(a, "/api/messages/" + msg + "/send", obj()).expect(200).str("status")).isEqualTo("ENVIADO");
        assertThat(MAILS.poll(5, TimeUnit.SECONDS)).contains("To: berta@correo.example", "nota.txt", "Le esperamos el martes.");
        post(a, "/api/messages/" + msg + "/send", obj()).expect(409);
        assertThat(MAILS).isEmpty();
    }

    @Test
    void siElCorreoFallaRecuperarLaClaveNoDelataQueCuentasExistenYLaInvitacionSeDeshace() throws Exception {
        Actor a = actor(newOrg(), "ADMIN");
        reject = true;
        post(null, "/api/auth/password/forgot", obj("email", a.email())).expect(200);
        post(null, "/api/auth/password/forgot", obj("email", "nadie@prueba.example")).expect(200);
        String mail = "nueva" + UUID.randomUUID().toString().substring(0, 8) + "@prueba.example";
        UUID role = provisioner.role(a.org(), "ABOGADO");
        assertThat(post(a, "/api/users/invite", obj("fullName", "Nueva", "email", mail, "roleId", role)).expect(503).str("code")).isEqualTo("CORREO");
        assertThat(get(a, "/api/users").expect(200).json().toString()).doesNotContain(mail);

        reject = false;
        Res ok = post(a, "/api/users/invite", obj("fullName", "Nueva", "email", mail, "roleId", role)).expect(200);
        assertThat(ok.json().has("link")).as("con correo real, el enlace solo viaja por correo").isFalse();
        assertThat(MAILS.poll(5, TimeUnit.SECONDS)).contains("To: " + mail, "/activar?token=");
        post(null, "/api/auth/password/forgot", obj("email", a.email())).expect(200);
        assertThat(MAILS.poll(5, TimeUnit.SECONDS)).contains("To: " + a.email(), "/restablecer?token=");
    }

    @Test
    void laActivacionDelPrimerAdministradorSeReintentaSiElCorreoFalla() throws Exception {
        String mail = "jefe" + UUID.randomUUID().toString().substring(0, 8) + "@prueba.example";
        UUID org = newOrg(), role = provisioner.role(org, "ADMIN");
        UUID user = tenants.asSystem(() -> db.insert("insert into users (email, full_name) values (:m, 'Administrador')", "m", mail));
        tenants.runInOrg(org, user, () -> db.run("insert into memberships (user_id, role_id) values (:u, :r)", "u", user, "r", role));
        ReflectionTestUtils.setField(provisioner, "bootstrapOrg", "Despacho inicial");
        ReflectionTestUtils.setField(provisioner, "bootstrapEmail", mail.toUpperCase());
        try {
            long before = tenants.asSystem(() -> db.count("select count(*) from organizations"));
            reject = true;
            ReflectionTestUtils.invokeMethod(provisioner, "bootstrap");
            assertThat(MAILS).as("un fallo del correo no impide arrancar").isEmpty();
            reject = false;
            ReflectionTestUtils.invokeMethod(provisioner, "bootstrap");
            assertThat(MAILS.poll(5, TimeUnit.SECONDS).replace("=\n", "")).contains("To: " + mail, "/activar?token=");
            ReflectionTestUtils.invokeMethod(provisioner, "bootstrap");
            assertThat(MAILS).as("con un enlace válido no se envía otro").isEmpty();
            assertThat(tenants.asSystem(() -> db.count("select count(*) from organizations"))).isEqualTo(before);
        } finally {
            ReflectionTestUtils.setField(provisioner, "bootstrapOrg", "");
            ReflectionTestUtils.setField(provisioner, "bootstrapEmail", "");
        }
    }

    @Test
    void elAntivirusDecideYSiNoRespondeNadaSeGuarda() {
        Actor a = actor(newOrg(), "ADMIN");
        var meta = obj("caseId", newCase(a, newClient(a, "Nil", "Sanz"), "Asunto"), "name", "nota", "category", "OTRO");
        UUID clean = upload(a, "/api/documents", "file", "nota.txt", "Texto corriente".getBytes(), meta).expect(200).id();
        assertThat(get(a, "/api/documents/" + clean).expect(200).json().toString()).contains("LIMPIO");
        verdict = "stream: Win.Test.EICAR_HDB-1 FOUND";
        assertThat(upload(a, "/api/documents", "file", "nota.txt", "Otro texto".getBytes(), meta).expect(422).json().toString()).contains("amenaza");
        for (String broken : new String[] {null, "INSTREAM size limit exceeded. ERROR"}) {
            verdict = broken;
            upload(a, "/api/documents", "file", "nota.txt", "Tercer texto".getBytes(), meta).expect(503);
        }
        assertThat(get(a, "/api/documents").expect(200).json().path("total").asInt()).isEqualTo(1);
    }

    @Test
    void elAlmacenS3GuardaCifradoYUnaCaidaNoDejaDocumentosAMedias() {
        Actor a = actor(newOrg(), "ADMIN");
        var meta = obj("caseId", newCase(a, newClient(a, "Iria", "Vaz"), "Asunto"), "name", "nota", "category", "OTRO");
        byte[] content = "Contenido confidencial de la nota".getBytes(StandardCharsets.UTF_8);
        UUID doc = upload(a, "/api/documents", "file", "nota.txt", content, meta).expect(200).id();
        assertThat(OBJECTS).hasSize(1).allSatisfy((key, stored) -> {
            assertThat(key).startsWith("/pruebas/" + a.org());
            assertThat(new String(stored, StandardCharsets.ISO_8859_1)).doesNotContain("confidencial");
        });
        String url = post(a, "/api/documents/" + doc + "/link", obj("versionNo", 1, "inline", false)).expect(200).str("url");
        assertThat(get(a, url).expect(200).raw().getContentAsByteArray()).isEqualTo(content);

        storageDown = true;
        assertThat(upload(a, "/api/documents", "file", "otra.txt", content, meta).expect(503).str("code")).isEqualTo("ALMACEN");
        get(a, url).expect(503);
        assertThat(get(a, "/api/documents").expect(200).json().path("total").asInt()).isEqualTo(1);
        storageDown = false;
        get(a, url).expect(200);
    }
}
