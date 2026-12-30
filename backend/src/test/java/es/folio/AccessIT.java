package es.folio;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import es.folio.security.Totp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

/** Autenticación, sesiones, permisos por rol y aislamiento entre despachos. */
class AccessIT extends IntegrationTest {
    @Test
    void sinSesionNoHayDatosYSinCsrfNoHayEscritura() throws Exception {
        assertThat(get(null, "/api/clients").status()).isEqualTo(401);
        Actor a = actor(newOrg(), "ADMIN");
        var r = mvc.perform(MockMvcRequestBuilders.post("/api/clients").cookie(new jakarta.servlet.http.Cookie("FOLIO_SESSION", a.cookie())).contentType(MediaType.APPLICATION_JSON).content("{}")).andReturn().getResponse();
        assertThat(r.getStatus()).isEqualTo(403);
    }

    @Test
    void bloqueaTrasCincoIntentosYNoRevelaSiElCorreoExiste() {
        Actor a = actor(newOrg(), "ABOGADO");
        Res unknown = post(null, "/api/auth/login", Map.of("email", "nadie@prueba.example", "password", "loquesea-largo"));
        Res wrong = post(null, "/api/auth/login", Map.of("email", a.email(), "password", "loquesea-largo"));
        assertThat(wrong.status()).isEqualTo(unknown.status()).isEqualTo(401);
        assertThat(wrong.str("message")).isEqualTo(unknown.str("message"));
        for (int i = 0; i < 4; i++) post(null, "/api/auth/login", Map.of("email", a.email(), "password", "loquesea-largo"));
        assertThat(login(a.email(), PASSWORD)).as("la clave buena tampoco entra durante el bloqueo").isNull();
    }

    @Test
    void cerrarSesionInvalidaLaCookie() {
        Actor a = actor(newOrg(), "ABOGADO");
        get(a, "/api/cases").expect(200);
        assertThat(post(a, "/api/auth/logout", null).status()).isBetween(200, 204);
        assertThat(get(a, "/api/cases").status()).isEqualTo(401);
    }

    @Test
    void segundoFactorEsImprescindibleCuandoEstaActivo() {
        Actor a = actor(newOrg(), "ABOGADO");
        String secret = post(a, "/api/auth/mfa/setup", Map.of("password", PASSWORD)).expect(200).str("secret");
        long step = Instant.now().getEpochSecond() / 30;
        post(a, "/api/auth/mfa/enable", Map.of("code", Totp.code(secret, step - 1))).expect(200);
        Res r = post(null, "/api/auth/login", Map.of("email", a.email(), "password", PASSWORD)).expect(200);
        assertThat(r.json().path("mfaRequired").asBoolean()).isTrue();
        Actor half = new Actor(a.org(), a.id(), a.email(), r.raw().getCookie("FOLIO_SESSION").getValue());
        assertThat(get(half, "/api/cases").status()).isIn(401, 403);
        assertThat(post(half, "/api/auth/mfa", Map.of("code", "000000")).status()).isGreaterThanOrEqualTo(400);
        Res ok = post(half, "/api/auth/mfa", Map.of("code", Totp.code(secret, step))).expect(200);
        Actor full = new Actor(a.org(), a.id(), a.email(), ok.raw().getCookie("FOLIO_SESSION") == null ? half.cookie() : ok.raw().getCookie("FOLIO_SESSION").getValue());
        get(full, "/api/cases").expect(200);
    }

    @Test
    void cadaRolVeSoloLoQueLeCorresponde() {
        UUID org = newOrg();
        Actor admin = actor(org, "ADMIN");
        Actor lawyer = actor(org, "ABOGADO");
        Actor office = actor(org, "ADMINISTRACION");
        Actor junior = actor(org, "COLABORADOR");
        UUID c = newClient(admin, "Rosa", "Luna");
        UUID own = post(admin, "/api/cases", obj("title", "Propio", "clientId", c, "areaId", area(admin), "responsibleId", lawyer.id(), "collaboratorIds", List.of(junior.id()), "description", "Estrategia reservada")).expect(200).id();
        UUID other = newCase(admin, c, "Ajeno");
        get(lawyer, "/api/cases/" + own).expect(200);
        get(lawyer, "/api/cases/" + other).expect(404);
        get(junior, "/api/cases/" + own).expect(200);
        get(junior, "/api/cases/" + other).expect(404);
        assertThat(post(junior, "/api/cases", obj("title", "x", "clientId", c, "areaId", area(admin), "responsibleId", junior.id())).status()).isEqualTo(403);
        // Administración ve el expediente, pero no su contenido jurídico.
        assertThat(get(office, "/api/cases/" + own).expect(200).json().path("case").path("description").isNull()).isTrue();
        get(office, "/api/cases/" + own + "/activities").expect(403);
        for (String url : List.of("/api/users", "/api/audit", "/api/roles")) get(lawyer, url).expect(403);
        Actor portal = actor(org, "CLIENTE", c);
        for (String url : List.of("/api/clients", "/api/cases", "/api/cases/" + own, "/api/staff", "/api/catalogs")) get(portal, url).expect(403);
    }

    @Test
    void unDespachoNoPuedeVerNiTocarDatosDeOtro() {
        Actor a = actor(newOrg(), "ADMIN");
        Actor b = actor(newOrg(), "ADMIN");
        UUID ca = newClient(a, "Nuria", "Campos");
        UUID ka = newCase(a, ca, "Reservado");
        assertThat(get(b, "/api/clients").json().path("total").asInt()).isZero();
        get(b, "/api/clients/" + ca).expect(404);
        get(b, "/api/cases/" + ka).expect(404);
        put(b, "/api/clients/" + ca, obj("kind", "PERSONA_FISICA", "firstName", "Robo", "version", 0)).expect(404);
        delete(b, "/api/clients/" + ca).expect(404);
        post(b, "/api/cases", obj("title", "Cruce", "clientId", ca, "areaId", area(b), "responsibleId", b.id())).expect(404);
        UUID cb = newClient(b, "Nuria", "Campos");
        post(b, "/api/cases", obj("title", "Cruce", "clientId", cb, "areaId", area(a), "responsibleId", b.id())).expect(422);
        post(b, "/api/cases", obj("title", "Cruce", "clientId", cb, "areaId", area(b), "responsibleId", a.id())).expect(422);
    }

    @Test
    void elMotorAislaInclusoSiLaConsultaOlvidaElFiltro() {
        Actor a = actor(newOrg(), "ADMIN");
        Actor b = actor(newOrg(), "ADMIN");
        UUID ca = newClient(a, "Óscar", "Rey");
        assertThat(tenants.<Long>inOrg(b.org(), b.id(), () -> db.count("select count(*) from clients where id = :id", "id", ca))).isZero();
        assertThat(tenants.<Integer>inOrg(b.org(), b.id(), () -> db.run("update clients set notes = 'x' where id = :id", "id", ca))).isZero();
        assertThatThrownBy(() -> tenants.inOrg(b.org(), b.id(), () -> db.run("insert into clients (org_id, kind, first_name) values (:o, 'PERSONA_FISICA', 'Intruso')", "o", a.org()))).hasStackTraceContaining("row-level security");
        assertThat(db.count("select count(*) from clients")).as("sin ámbito no se ve nada").isZero();
    }

    /** Toda tabla con despacho debe tener RLS: detecta olvidos en migraciones futuras. */
    @Test
    void ningunaTablaConDespachoQuedaSinProteger() {
        List<String> open = tenants.asSystem(() -> db.list(String.class, """
                select c.relname from pg_class c join pg_namespace n on n.oid = c.relnamespace where n.nspname = 'public' and c.relkind = 'r' and not c.relrowsecurity
                and exists (select 1 from pg_attribute a where a.attrelid = c.oid and a.attname = 'org_id')"""));
        assertThat(open).isEmpty();
        assertThat(tenants.<Boolean>asSystem(() -> db.one(Boolean.class, "select rolsuper or rolbypassrls from pg_roles where rolname = current_user").orElseThrow())).isFalse();
    }

    @Test
    void laAuditoriaNoSePuedeAlterar() {
        Actor a = actor(newOrg(), "ADMIN");
        newClient(a, "Ágata", "Pons");
        assertThat(get(a, "/api/audit").expect(200).json().path("items").size()).isPositive();
        assertThatThrownBy(() -> tenants.inOrg(a.org(), a.id(), () -> db.run("update audit_log set summary = 'x'"))).hasStackTraceContaining("permission denied");
        assertThatThrownBy(() -> tenants.inOrg(a.org(), a.id(), () -> db.run("delete from audit_log"))).hasStackTraceContaining("permission denied");
    }

    @Test
    void nadiePuedeEscalarPrivilegios() {
        UUID org = newOrg();
        Actor admin = actor(org, "ADMIN");
        Actor lawyer = actor(org, "ABOGADO");
        UUID adminRole = provisioner.role(org, "ADMIN");
        put(lawyer, "/api/users/" + lawyer.id(), obj("roleId", adminRole, "active", true)).expect(403);
        put(lawyer, "/api/roles/" + provisioner.role(org, "ABOGADO") + "/permissions", Map.of("permissions", List.of("users.manage"))).expect(403);
        // El último administrador no puede desactivarse a sí mismo y dejar el despacho sin control.
        assertThat(put(admin, "/api/users/" + admin.id(), obj("roleId", provisioner.role(org, "ABOGADO"), "active", true)).status()).isBetween(400, 422);
    }
}
