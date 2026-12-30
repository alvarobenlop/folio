package es.folio;

import static org.assertj.core.api.Assertions.assertThat;

import es.folio.security.Can;
import es.folio.security.Permissions;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

/** Todas las rutas registradas, no una muestra: una ruta nueva sin proteger hace fallar estas pruebas. */
class MatrixIT extends IntegrationTest {
    private static final Set<String> PUBLIC = Set.of("/api/auth/session", "/api/auth/login", "/api/auth/logout", "/api/auth/password/forgot", "/api/auth/password/reset", "/api/auth/verify-email");
    @Autowired @Qualifier("requestMappingHandlerMapping") private RequestMappingHandlerMapping mapping;
    private int calls;

    record Route(String method, String path) {}

    private List<Route> routes() {
        List<Route> out = new ArrayList<>();
        mapping.getHandlerMethods().keySet().forEach(i -> i.getPatternValues().stream().filter(p -> p.startsWith("/api/"))
                .forEach(p -> i.getMethodsCondition().getMethods().forEach(m -> out.add(new Route(m.name(), p)))));
        assertThat(out).hasSizeGreaterThan(200);
        return out;
    }

    private int status(Actor a, Route r, UUID id) {
        if (++calls % 300 == 0) limiter.reset();
        String url = r.path.replaceAll("\\{[^}]+}", id.toString());
        return call(a, r.method, url, "GET".equals(r.method) ? null : Map.of()).status();
    }

    @Test
    void sinSesionTodoResponde401() {
        for (Route r : routes()) if (!PUBLIC.contains(r.path)) assertThat(status(null, r, UUID.randomUUID())).as(r.toString()).isEqualTo(401);
    }

    /** La baja vale en el acto, aunque la sesión siga abierta y sin caducar: ninguna ruta responde y no se puede volver a entrar. */
    @Test
    void quienEstaDeBajaNoAlcanzaNingunaRuta() {
        Actor a = furnished();
        Map<String, List<UUID>> ids = ids(a);
        Actor gone = actor(a.org(), "ADMIN");
        get(gone, "/api/cases").expect(200);
        tenants.runInOrg(a.org(), a.id(), () -> db.run("update memberships set active = false where user_id = :u", "u", gone.id()));
        Map<String, String> before = snapshot(a);
        for (Route r : routes()) if (!PUBLIC.contains(r.path)) for (UUID id : some(r, ids)) assertThat(status(gone, r, id)).as(r.toString()).isEqualTo(401);
        assertThat(snapshot(a)).isEqualTo(before);
        assertThat(login(gone.email(), PASSWORD)).isNull();
    }

    /** Con identificadores reales de su propio despacho, incluido su propio expediente. */
    @Test
    void elClienteDelPortalNoEntraEnNingunaRutaDelDespacho() {
        Actor a = furnished();
        Map<String, List<UUID>> ids = ids(a);
        Actor p = actor(a.org(), "CLIENTE", ids.get("clients").getFirst());
        Map<String, String> before = snapshot(a);
        for (Route r : routes()) {
            if (r.path.startsWith("/api/auth/") || r.path.startsWith("/api/portal/") || r.path.startsWith("/api/files/")) continue;
            for (UUID id : some(r, ids)) assertThat(status(p, r, id)).as(r.toString()).isEqualTo(403);
        }
        assertThat(snapshot(a)).isEqualTo(before);
    }

    /** Un identificador de cada tabla si la ruta lo pide; si no, basta una llamada. */
    private static List<UUID> some(Route r, Map<String, List<UUID>> ids) {
        return r.path.contains("{") ? ids.values().stream().map(List::getFirst).toList() : List.of(UUID.randomUUID());
    }

    /** Cada papel contra cada permiso que no tiene, con identificadores reales. Un cuerpo vacío puede rechazarse por incompleto antes que por permiso: nunca se ejecuta. */
    @Test
    void ningunPapelUsaPermisosQueNoTiene() {
        Actor a = furnished();
        Map<String, List<UUID>> ids = ids(a);
        Map<String, Actor> actors = new LinkedHashMap<>();
        for (Permissions.RoleDef d : Permissions.ROLES) if (!d.code().equals("CLIENTE") && !d.code().equals("ADMIN")) actors.put(d.code(), actor(a.org(), d.code()));
        Map<String, String> before = snapshot(a);
        List<String> wrong = new ArrayList<>();
        int denied = 0;
        for (var h : mapping.getHandlerMethods().entrySet()) {
            Can can = AnnotatedElementUtils.findMergedAnnotation(h.getValue().getMethod(), Can.class);
            if (can == null) can = AnnotatedElementUtils.findMergedAnnotation(h.getValue().getBeanType(), Can.class);
            if (can == null) continue;
            String need = can.value();
            for (Permissions.RoleDef d : Permissions.ROLES) {
                if (!actors.containsKey(d.code()) || d.permissions().contains(need)) continue;
                for (String p : h.getKey().getPatternValues()) for (var m : h.getKey().getMethodsCondition().getMethods()) {
                    Route r = new Route(m.name(), p);
                    for (UUID id : some(r, ids)) {
                        int s = status(actors.get(d.code()), r, id);
                        if (s == 403) denied++;
                        else if (!Set.of(400, 415, 422).contains(s)) wrong.add(s + " " + d.code() + " " + m + " " + p + " exige " + need);
                    }
                }
            }
        }
        assertThat(wrong).isEmpty();
        assertThat(denied).isGreaterThan(200);
        assertThat(snapshot(a)).as("ningún intento cambia nada").isEqualTo(before);
        System.out.println("PAPELES: " + actors.keySet() + "; " + denied + " intentos respondidos con 403");
    }

    /** Se ataca cada ruta con todos los identificadores reales de otro despacho. Ninguna lectura los entrega y ninguna fila cambia. */
    @Test
    void otroDespachoNoAlcanzaNingunIdentificador() {
        Actor a = furnished();
        Actor b = actor(newOrg(), "ADMIN");
        Map<String, List<UUID>> ids = ids(a);
        assertThat(ids.keySet()).contains("clients", "contacts", "leads", "cases", "case_parties", "case_activities", "documents", "document_versions", "tasks", "appointments", "deadlines", "time_entries", "expenses",
                "retainers", "budgets", "invoices", "payments", "communication_threads", "messages", "ai_conversations", "ai_actions", "ai_drafts", "mcp_connections", "personas");
        List<Route> withId = routes().stream().filter(r -> r.path.contains("{") && !r.path.startsWith("/api/portal/") && !r.path.startsWith("/api/files/") && !r.path.startsWith("/api/auth/")).toList();

        // Control: el dueño sí obtiene cada recurso. Sin esto, un 404 general pasaría por seguridad.
        Set<String> reached = new TreeSet<>();
        for (Route r : withId) if ("GET".equals(r.method)) for (List<UUID> l : ids.values()) if (status(a, r, l.getFirst()) == 200) reached.add(r.path);
        Map<String, String> before = snapshot(a);

        List<String> leaks = new ArrayList<>();
        for (Route r : withId) {
            for (var e : ids.entrySet()) for (UUID id : e.getValue()) {
                int s = status(b, r, id);
                if (s >= 500 || "GET".equals(r.method) && s < 400) leaks.add(s + " " + r + " con " + e.getKey());
            }
        }
        assertThat(leaks).isEmpty();
        assertThat(snapshot(a)).isEqualTo(before);
        Set<String> gets = new TreeSet<>(withId.stream().filter(r -> "GET".equals(r.method)).map(Route::path).toList());
        gets.removeAll(reached);
        System.out.println("MATRIZ: " + routes().size() + " rutas; " + withId.size() + " con identificador; " + reached.size() + " lecturas con control positivo; sin control: " + gets + "; " + calls + " peticiones");
        assertThat(reached).hasSizeGreaterThan(gets.size());
    }

    private Actor furnished() {
        Actor a = actor(newOrg(), "ADMIN");
        String today = LocalDate.now().toString();
        tenants.runInOrg(a.org(), a.id(), () -> db.run("update organizations set tax_id = 'B12345674', address = 'Calle Mayor 1' where id = :o", "o", a.org()));
        UUID c = post(a, "/api/clients", obj("kind", "PERSONA_FISICA", "firstName", "Inés", "lastName", "Robledo", "taxId", "12345678Z", "email", "ines@correo.example", "address", "Calle Sol 2")).expect(200).id();
        post(a, "/api/contacts", obj("clientId", c, "kind", "REPRESENTANTE", "name", "Luis Vega")).expect(200);
        post(a, "/api/leads", obj("name", "Iván Lozano", "status", "NUEVO")).expect(200);
        UUID k = post(a, "/api/cases", obj("title", "Reservado", "clientId", c, "areaId", area(a), "responsibleId", a.id(), "parties", List.of(obj("kind", "CONTRARIO", "name", "Muebles Ficticios")))).expect(200).id();
        post(a, "/api/cases/" + k + "/activities", obj("type", "LLAMADA", "title", "Llamada")).expect(200);
        textStatus(a, newDocument(a, k, "Contrato", "CONTRATO", "La penalización es de 50 euros."));
        post(a, "/api/tasks", obj("title", "Tarea", "caseId", k)).expect(200);
        post(a, "/api/appointments", obj("title", "Reunión", "type", "REUNION", "startsAt", today + "T10:00:00Z", "caseId", k)).expect(200);
        post(a, "/api/deadlines", obj("caseId", k, "title", "Contestar", "dueOn", LocalDate.now().plusDays(9).toString())).expect(200);
        post(a, "/api/time-entries", obj("caseId", k, "workedOn", today, "minutes", 90, "activityType", "Estudio", "billable", true)).expect(200);
        post(a, "/api/expenses", obj("caseId", k, "kind", "PROCURADOR", "treatment", "SUPLIDO", "description", "Derechos", "incurredOn", today, "amount", 80, "vatRate", 21, "billable", true)).expect(200);
        UUID r = post(a, "/api/retainers", obj("caseId", k, "concept", "Provisión", "requestedAmount", 200)).expect(200).id();
        post(a, "/api/retainers/" + r + "/movements", obj("kind", "COBRO", "amount", 200, "idempotencyKey", "m1")).expect(200);
        var line = List.of(obj("kind", "HONORARIOS", "description", "Consulta", "quantity", 1, "unitPrice", 100, "vatRate", 21));
        post(a, "/api/budgets", obj("clientId", c, "caseId", k, "title", "Presupuesto", "lines", line)).expect(200);
        UUID i = post(a, "/api/invoices", obj("clientId", c, "caseId", k, "lines", line)).expect(200).id();
        post(a, "/api/invoices/" + i + "/issue", obj()).expect(200);
        post(a, "/api/invoices/" + i + "/payments", obj("amount", 10, "method", "TRANSFERENCIA", "paidOn", today, "idempotencyKey", "p1")).expect(200);
        post(a, "/api/recurring-fees", obj("clientId", c, "name", "Iguala", "amount", 300, "period", "MENSUAL", "nextInvoiceOn", LocalDate.now().plusDays(20).toString(), "vatRate", 21, "active", true)).expect(200);
        post(a, "/api/threads", obj("channel", "EMAIL", "subject", "Estado", "clientId", c, "caseId", k, "body", "Hola")).expect(200);
        post(a, "/api/ai/ask", obj("caseId", k, "message", "Crea una tarea para llamar al procurador")).expect(200);
        post(a, "/api/ai/drafts", obj("caseId", k, "kind", "REQUERIMIENTO", "instructions", "Reclamar el pago")).expect(200);
        post(a, "/api/mcp-connections", obj("name", "Escritorio", "canWrite", false, "days", 30)).expect(200);
        return a;
    }

    private List<String> tables() {
        return db.list(String.class, "select c.table_name from information_schema.columns c join information_schema.tables t using (table_schema, table_name) where c.table_schema = 'public' and c.column_name = 'org_id' and t.table_type = 'BASE TABLE' order by 1");
    }

    /** Hasta dos identificadores reales de cada tabla, y los de las personas del despacho. */
    private Map<String, List<UUID>> ids(Actor a) {
        return tenants.inOrg(a.org(), a.id(), () -> {
            Map<String, List<UUID>> out = new LinkedHashMap<>();
            Set<String> uuid = new java.util.HashSet<>(db.list(String.class, "select table_name from information_schema.columns where table_schema = 'public' and column_name = 'id' and data_type = 'uuid'"));
            for (String t : tables()) {
                if (!uuid.contains(t)) continue;
                List<UUID> l = db.list(UUID.class, "select id from " + t + " where org_id = :o limit 2", "o", a.org());
                if (!l.isEmpty()) out.put(t, l);
            }
            out.put("personas", List.of(a.id()));
            return out;
        });
    }

    private Map<String, String> snapshot(Actor a) {
        return tenants.inOrg(a.org(), a.id(), () -> {
            Map<String, String> out = new LinkedHashMap<>();
            for (String t : tables()) out.put(t, db.one(String.class, "select md5(coalesce(string_agg(x::text, '|' order by x::text), '')) from " + t + " x where org_id = :o", "o", a.org()).orElse(""));
            return out;
        });
    }
}
