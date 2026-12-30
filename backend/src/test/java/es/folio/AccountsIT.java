package es.folio;

import static org.assertj.core.api.Assertions.assertThat;

import es.folio.security.Totp;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Ciclo de vida de las cuentas: invitación, contraseñas, correo, segundo factor, sesiones y administración. */
class AccountsIT extends IntegrationTest {
    private static final String NEW = "otra-clave-bien-larga";

    /** Último enlace que la aplicación ha dejado en la bandeja de demostración para ese correo. */
    private static String token(String mail) throws IOException {
        return token(mail, 0);
    }

    /** Solo entre los mensajes escritos desde ese instante: el nombre del archivo empieza por la hora. */
    private static String token(String mail, long since) throws IOException {
        try (var files = Files.list(Path.of("target/test-outbox"))) {
            return files.filter(f -> Long.parseLong(f.getFileName().toString().split("-")[0]) >= since).filter(f -> read(f).contains("Para: " + mail + "\n") && read(f).contains("token=")).max(java.util.Comparator.comparing(f -> f.toFile().lastModified()))
                    .map(f -> read(f).replaceAll("(?s).*token=([\\w-]+).*", "$1")).orElseThrow(() -> new AssertionError("No hay correo para " + mail));
        }
    }

    private static String read(Path p) {
        try {
            return Files.readString(p);
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    private UUID role(Actor admin, String code) {
        for (var r : get(admin, "/api/roles").expect(200).json()) if (code.equals(r.path("code").asString())) return UUID.fromString(r.path("id").asString());
        throw new AssertionError(code);
    }

    @Test
    void invitarActivarYDesactivar() {
        Actor a = actor(newOrg(), "ADMIN");
        String mail = "nueva" + UUID.randomUUID().toString().substring(0, 8) + "@prueba.example";
        var in = obj("fullName", "Nueva Persona", "email", mail, "roleId", role(a, "ABOGADO"));
        String link = post(a, "/api/users/invite", in).expect(200).str("link");
        assertThat(post(a, "/api/users/invite", in).expect(422).json().path("fields").has("email")).isTrue();
        String token = link.substring(link.indexOf("token=") + 6);
        // Mientras no active la cuenta no puede entrar.
        assertThat(login(mail, NEW)).isNull();
        assertThat(post(null, "/api/auth/password/reset", obj("token", token, "password", "corta")).expect(422).json().path("fields").has("password")).isTrue();
        post(null, "/api/auth/password/reset", obj("token", token, "password", NEW)).expect(200);
        post(null, "/api/auth/password/reset", obj("token", token, "password", NEW)).expect(422);
        String cookie = login(mail, NEW);
        assertThat(cookie).isNotNull();
        UUID id = null;
        for (var u : get(a, "/api/users").expect(200).json()) if (mail.equals(u.path("email").asString())) id = UUID.fromString(u.path("id").asString());
        Actor n = new Actor(a.org(), id, mail, cookie);
        get(n, "/api/cases").expect(200);
        post(a, "/api/users/" + id + "/resend", obj()).expect(404);
        put(a, "/api/users/" + id, obj("roleId", role(a, "ABOGADO"), "active", false)).expect(200);
        get(n, "/api/cases").expect(401);
        assertThat(login(mail, NEW)).isNull();
        put(a, "/api/users/" + a.id(), obj("roleId", role(a, "ADMIN"), "active", false)).expect(422);
        assertThat(get(a, "/api/audit?size=50").expect(200).json().toString()).contains("Invitación a Nueva Persona", "desactivado");
        assertThat(get(a, "/api/access-log").expect(200).json().toString()).contains("CUENTA_ACTIVADA");
    }

    @Test
    void laInvitacionDeOtroDespachoNoEntregaElEnlaceDeUnaCuentaAjena() {
        Actor a = actor(newOrg(), "ADMIN");
        Actor b = actor(newOrg(), "ADMIN");
        String mail = "compartida" + UUID.randomUUID().toString().substring(0, 8) + "@prueba.example";
        assertThat(post(a, "/api/users/invite", obj("fullName", "Compartida", "email", mail, "roleId", role(a, "ADMIN"))).expect(200).json().has("link")).isTrue();
        assertThat(post(b, "/api/users/invite", obj("fullName", "Compartida", "email", mail, "roleId", role(b, "COLABORADOR"))).expect(200).json().has("link")).isFalse();
    }

    @Test
    void recuperarLaContrasenaCierraLasSesiones() throws Exception {
        Actor a = actor(newOrg(), "ABOGADO");
        long since = System.currentTimeMillis();
        post(null, "/api/auth/password/forgot", obj("email", a.email())).expect(200);
        post(null, "/api/auth/password/forgot", obj("email", "nadie@prueba.example")).expect(200);
        String token = null;
        // El correo se prepara aparte de la petición.
        for (int i = 0; token == null; i++) {
            try {
                token = token(a.email(), since);
            } catch (AssertionError e) {
                if (i == 50) throw e;
                Thread.sleep(100);
            }
        }
        post(null, "/api/auth/password/reset", obj("token", "inventado", "password", NEW)).expect(422);
        post(null, "/api/auth/password/reset", obj("token", token, "password", NEW)).expect(200);
        get(a, "/api/cases").expect(401);
        assertThat(login(a.email(), PASSWORD)).isNull();
        assertThat(login(a.email(), NEW)).isNotNull();
    }

    @Test
    void cambiarContrasenaVerificarCorreoYGestionarSesiones() throws IOException {
        Actor a = actor(newOrg(), "ABOGADO");
        Actor other = new Actor(a.org(), a.id(), a.email(), login(a.email(), PASSWORD));
        assertThat(get(a, "/api/auth/sessions").expect(200).json().size()).isEqualTo(2);
        assertThat(post(a, "/api/auth/password/change", obj("current", "mala", "password", NEW)).expect(422).json().path("fields").has("current")).isTrue();
        assertThat(post(a, "/api/auth/password/change", obj("current", PASSWORD, "password", "aaaaaaaaaaaaaa")).expect(422).json().path("fields").has("password")).isTrue();
        post(a, "/api/auth/password/change", obj("current", PASSWORD, "password", NEW)).expect(200);
        get(other, "/api/cases").expect(401);
        get(a, "/api/cases").expect(200);

        tenants.asSystem(() -> db.run("update users set email_verified_at = null where id = :u", "u", a.id()));
        assertThat(get(a, "/api/auth/session").json().path("emailVerified").asBoolean()).isFalse();
        post(a, "/api/auth/verify-email/send", obj()).expect(200);
        post(null, "/api/auth/verify-email", obj("token", token(a.email()))).expect(200);
        assertThat(get(a, "/api/auth/session").json().path("emailVerified").asBoolean()).isTrue();

        put(a, "/api/auth/profile", obj("fullName", "Nombre Cambiado", "phone", "600000000")).expect(200);
        assertThat(get(a, "/api/auth/session").json().path("user").path("name").asString()).isEqualTo("Nombre Cambiado");
        assertThat(get(a, "/api/auth/access-log").expect(200).json().toString()).contains("CONTRASENA_CAMBIADA");

        Actor third = new Actor(a.org(), a.id(), a.email(), login(a.email(), NEW));
        delete(a, "/api/auth/sessions").expect(200);
        get(third, "/api/cases").expect(401);
        get(a, "/api/cases").expect(200);
    }

    @Test
    void segundoFactorConCodigosDeRecuperacionDeUnSoloUso() {
        Actor a = actor(newOrg(), "ABOGADO");
        String secret = post(a, "/api/auth/mfa/setup", obj()).expect(200).str("secret");
        post(a, "/api/auth/mfa/enable", obj("code", "000000x")).expect(422);
        var codes = post(a, "/api/auth/mfa/enable", obj("code", Totp.code(secret, System.currentTimeMillis() / 30_000))).expect(200).json().path("recoveryCodes");
        assertThat(codes.size()).isGreaterThanOrEqualTo(8);
        String recovery = codes.path(0).asString();
        Actor pending = new Actor(a.org(), a.id(), a.email(), login(a.email(), PASSWORD));
        get(pending, "/api/cases").expect(403);
        var ok = post(pending, "/api/auth/mfa", obj("code", recovery)).expect(200);
        get(new Actor(a.org(), a.id(), a.email(), ok.raw().getCookie("FOLIO_SESSION").getValue()), "/api/cases").expect(200);
        Actor again = new Actor(a.org(), a.id(), a.email(), login(a.email(), PASSWORD));
        post(again, "/api/auth/mfa", obj("code", recovery)).expect(422);
        post(a, "/api/auth/mfa/disable", obj("password", "mala")).expect(422);
        post(a, "/api/auth/mfa/disable", obj("password", PASSWORD)).expect(200);
        assertThat(post(null, "/api/auth/login", obj("email", a.email(), "password", PASSWORD)).expect(200).json().path("mfaRequired").asBoolean()).isFalse();
    }

    @Test
    void cambiarDeDespachoCambiaPermisosYDatos() {
        Actor a = actor(newOrg(), "ADMIN");
        UUID second = newOrg();
        UUID lawyer = provisioner.role(second, "ABOGADO");
        tenants.runInOrg(second, a.id(), () -> db.run("insert into memberships (user_id, role_id) values (:u, :r)", "u", a.id(), "r", lawyer));
        newClient(a, "Solo", "Primero");
        post(a, "/api/auth/switch-org", obj("orgId", newOrg())).expect(404);
        post(a, "/api/auth/switch-org", obj("orgId", second)).expect(200);
        assertThat(get(a, "/api/clients").expect(200).json().path("total").asInt()).isZero();
        get(a, "/api/users").expect(403);
        assertThat(get(a, "/api/auth/session").json().path("user").path("role").asString()).isEqualTo("ABOGADO");
    }

    @Test
    void rolesYConfiguracionDelDespacho() {
        Actor a = actor(newOrg(), "ADMIN");
        UUID intern = role(a, "COLABORADOR");
        put(a, "/api/roles/" + role(a, "ADMIN") + "/permissions", obj("permissions", List.of())).expect(422);
        put(a, "/api/roles/" + intern + "/permissions", obj("permissions", List.of("inventado"))).expect(422);
        Actor c = actor(a.org(), "COLABORADOR");
        get(c, "/api/clients").expect(200);
        put(a, "/api/roles/" + intern + "/permissions", obj("permissions", List.of("tasks.use"))).expect(200);
        get(c, "/api/clients").expect(403);
        get(c, "/api/tasks").expect(200);

        var s = obj("name", "Nombre nuevo", "regionCode", "CT", "timezone", "Europe/Madrid", "caseRefPattern", "EXP-{YY}-{NNNN}", "reminderDays", List.of(5, 1), "documentMaxMb", 10, "defaultIrpf", 15, "invoiceDueDays", 30, "retentionYears", 6);
        put(c, "/api/settings", s).expect(403);
        put(a, "/api/settings", s).expect(200);
        for (var bad : List.of(List.of("caseRefPattern", "EXP-{YY}"), List.of("caseRefPattern", "EXP-{NNN}"), List.of("timezone", "Marte/Olimpo"))) {
            var x = new java.util.LinkedHashMap<>(s);
            x.put(bad.get(0), bad.get(1));
            assertThat(put(a, "/api/settings", x).expect(422).json().path("fields").has(bad.get(0))).isTrue();
        }
        UUID kase = newCase(a, newClient(a, "Pau", "Riera"), "Asunto");
        assertThat(get(a, "/api/cases/" + kase).json().path("case").path("reference").asString()).matches("EXP-\\d{2}-0001");
        assertThat(get(a, "/api/permissions").expect(200).json().size()).isGreaterThan(20);
    }
}
