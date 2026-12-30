package es.folio;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.zaxxer.hikari.HikariDataSource;
import java.sql.Connection;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.JsonNode;

/** Dos despachos a la vez sobre las mismas conexiones: ninguna debe conservar el despacho anterior. */
class IsolationIT extends IntegrationTest {
    @Autowired HikariDataSource pool;

    private record Side(Actor actor, String mark, UUID client, UUID file, UUID document) {}

    private Side side(String mark) {
        Actor a = actor(newOrg(), "ADMIN");
        UUID c = newClient(a, mark, "Prueba");
        UUID k = newCase(a, c, "Asunto " + mark);
        post(a, "/api/tasks", obj("title", "Tarea " + mark, "caseId", k, "assigneeId", a.id(), "priority", "MEDIA")).expect(200);
        UUID d = newDocument(a, k, "Escrito " + mark, "ESCRITO", "Contenido reservado de " + mark);
        textStatus(a, d);
        return new Side(a, mark, c, k, d);
    }

    @Test
    void dosDespachosALaVezNuncaSeMezclan() throws Exception {
        Side a = side("Zafiro");
        Side b = side("Granate");
        int size = pool.getMaximumPoolSize();
        pool.setMaximumPoolSize(6);
        List<Future<String>> all = new ArrayList<>();
        try (var threads = Executors.newFixedThreadPool(20)) {
            for (int i = 0; i < 600; i++) {
                Side me = i % 2 == 0 ? a : b;
                Side other = me == a ? b : a;
                int n = i;
                all.add(threads.submit((Callable<String>) () -> visit(me, other, n)));
            }
        } finally {
            pool.setMaximumPoolSize(size);
        }
        List<String> leaks = new ArrayList<>();
        for (Future<String> f : all) if (f.get() != null) leaks.add(f.get());
        assertThat(leaks).isEmpty();
        // Las escrituras simultáneas acabaron cada una en su despacho.
        for (Side s : List.of(a, b)) {
            JsonNode log = get(s.actor, "/api/cases/" + s.file + "/activities").expect(200).json();
            assertThat(log.toString()).contains("Nota " + s.mark).doesNotContain("Nota " + (s == a ? b : a).mark);
        }
    }

    /** Alterna lecturas, escrituras, búsqueda en documentos, accesos cruzados y errores, que también devuelven la conexión. */
    private String visit(Side me, Side other, int n) {
        String url = switch (n / 2 % 10) {
            case 0 -> "/api/clients?size=50";
            case 1 -> "/api/cases?size=50";
            case 2 -> "/api/tasks?size=50";
            case 3 -> "/api/documents?size=50";
            case 4 -> "/api/search?q=" + other.mark;
            case 5 -> "/api/audit?size=50";
            case 6 -> "/api/ai/search?q=" + other.mark;
            case 7 -> {
                for (String u : List.of("/api/clients/" + other.client, "/api/cases/" + other.file, "/api/documents/" + other.document, "/api/cases/" + other.file + "/activities")) if (get(me.actor, u).status() != 404) yield "!cruce " + u;
                yield "/api/dashboard";
            }
            case 8 -> {
                if (post(me.actor, "/api/cases/" + me.file + "/activities", obj("type", "INTERNA", "title", "Nota " + me.mark)).status() != 200) yield "!escritura";
                yield "/api/cases/" + me.file;
            }
            default -> {
                if (post(me.actor, "/api/clients", obj("kind", "PERSONA_FISICA")).status() != 422) yield "!validación";
                yield "/api/clients/" + me.client;
            }
        };
        if (url.startsWith("!")) return me.mark + " " + url;
        Res r = get(me.actor, url);
        if (r.status() != 200) return me.mark + " " + url + " → " + r.status() + " " + r.json();
        // Buscar la marca del otro solo puede devolver, como mucho, la propia consulta.
        String body = r.json().toString().replaceAll("\"(q|query)\":\"[^\"]*\"", "");
        return body.contains(other.mark) ? me.mark + " ve datos de " + other.mark + " en " + url : null;
    }

    @Test
    void unaConexionReutilizadaNoConservaElDespacho() throws Exception {
        Side a = side("Topacio");
        for (int i = 0; i < 40; i++) get(a.actor, "/api/clients").expect(200);
        // Sin petición en curso, cualquier conexión del grupo vuelve sin despacho.
        for (int i = 0; i < 20; i++) assertThat(db.count("select count(*) from clients")).isZero();
        // Una conexión recién abierta, sin pasar por la aplicación, tampoco ve nada.
        try (Connection c = java.sql.DriverManager.getConnection(pool.getJdbcUrl(), pool.getUsername(), pool.getPassword()); var st = c.createStatement()) {
            for (String t : List.of("clients", "cases", "documents", "document_chunks", "invoices", "ai_messages", "audit_log")) {
                ResultSet r = st.executeQuery("select count(*) from " + t);
                r.next();
                assertThat(r.getLong(1)).as(t).isZero();
            }
        }
    }

    /** El rol que usa la aplicación no puede saltarse las políticas de ninguna forma: ni es dueño, ni superusuario, ni puede cambiar de rol. */
    @Test
    void lasConexionesNoCompilanLasConsultas() {
        assertThat(tenants.<String>asSystem(() -> db.one(String.class, "show jit").orElseThrow())).isEqualTo("off");
    }

    @Test
    void elRolDeLaAplicacionNoTieneAtajos() {
        assertThat(tenants.<List<String>>asSystem(() -> db.list(String.class, "select tablename from pg_tables where schemaname = 'public' and tableowner = current_user"))).isEmpty();
        assertThat(tenants.<List<String>>asSystem(() -> db.list(String.class, "select r.rolname from pg_roles r where r.rolname <> current_user and pg_has_role(current_user, r.oid, 'member')"))).isEmpty();
        assertThat(tenants.<Boolean>asSystem(() -> db.one(Boolean.class, "select rolcreaterole or rolcreatedb or rolreplication or rolsuper or rolbypassrls from pg_roles where rolname = current_user").orElseThrow())).isFalse();
        assertThatThrownBy(() -> tenants.asSystem(() -> db.run("alter table clients disable row level security"))).hasStackTraceContaining("must be owner");
        assertThatThrownBy(() -> tenants.asSystem(() -> db.run("update legal_provisions set body = ''"))).hasStackTraceContaining("permission denied");
        // Todas las políticas exigen el despacho o el modo de sistema: ninguna deja pasar filas ajenas sin condición.
        assertThat(tenants.<List<String>>asSystem(() -> db.list(String.class, "select tablename || '.' || policyname from pg_policies where schemaname = 'public' and coalesce(qual, with_check) !~ 'app_(org|orgs|system|user)\\('"))).isEmpty();
    }

    /** Las filas comunes (org_id nulo) se leen, pero un despacho no puede crearlas, cambiarlas ni borrarlas. */
    @Test
    void losRegistrosComunesNoAbrenLosPrivados() {
        Side a = side("Ámbar");
        Actor b = actor(newOrg(), "ADMIN");
        for (String t : tenants.<List<String>>asSystem(() -> db.list(String.class, "select c.table_name from information_schema.columns c join information_schema.tables t using (table_schema, table_name) where c.table_schema = 'public' and c.column_name = 'org_id' and c.is_nullable = 'YES' and t.table_type = 'BASE TABLE' order by 1"))) {
            assertThat(tenants.<Long>inOrg(b.org(), b.id(), () -> db.count("select count(*) from " + t + " where org_id = :o", "o", a.actor.org()))).as(t).isZero();
        }
        assertThat(tenants.<Integer>inOrg(b.org(), b.id(), () -> db.run("update deadline_rules set quantity = 99 where org_id is null"))).isZero();
        assertThat(tenants.<Integer>inOrg(b.org(), b.id(), () -> db.run("delete from holiday_calendars where org_id is null"))).isZero();
        assertThatThrownBy(() -> tenants.inOrg(b.org(), b.id(), () -> db.run("insert into holiday_calendars (org_id, scope, name, source, years) values (null, 'LOCAL', 'Falso', 'x', '{2026}')"))).hasStackTraceContaining("row-level security");
    }
}
