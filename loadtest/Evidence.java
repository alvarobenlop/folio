import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Planes reales de las consultas principales con la política RLS anterior (V2) y la actual (V5), y recuento de lo escrito durante la carga.
 * Los cambios de política se hacen dentro de una transacción que se deshace. Solo para la base local, sin carga en marcha.
 *   java -cp <postgresql.jar> loadtest/Evidence.java docs/performance
 */
class Evidence {
    static final String URL = System.getProperty("pgUrl", "jdbc:postgresql://localhost:54329/folio");
    /** Perfil que se cortó a medias: su último resumen es un mínimo, no el total. */
    static final String CUT = System.getProperty("cortado", "");
    static final List<String> TABLES = List.of("cases", "clients", "tasks", "deadlines", "appointments", "case_activities", "case_lawyers", "documents", "document_chunks", "practice_areas", "case_statuses", "memberships");
    static final String MINE = "(c.responsible_id = :me or exists (select 1 from case_lawyers acl where acl.case_id = c.id and acl.user_id = :me))";

    public static void main(String[] a) throws Exception {
        Map<String, String> q = new LinkedHashMap<>();
        q.put("Lista de expedientes, página 21", "select c.id, c.reference, k.display_name, s.name, (select min(d.due_on) from deadlines d where d.case_id = c.id and d.deleted_at is null and d.status in ('PROPUESTO','CONFIRMADO')) next_deadline from cases c join clients k on k.id = c.client_id join practice_areas a on a.id = c.area_id join case_statuses s on s.id = c.status_id where c.deleted_at is null and " + MINE + " order by c.year desc, c.number desc limit 25 offset 500");
        q.put("Buscar expedientes por texto", "select c.id, c.title from cases c where c.deleted_at is null and c.search like '%garcia%' and " + MINE + " limit 5");
        q.put("Buscador general, clientes", "select c.id, c.display_name from clients c where c.deleted_at is null and c.search like '%garcia%' limit 5");
        q.put("Buscador general, tareas", "select t.id, t.title from tasks t where t.deleted_at is null and t.search like '%valdemar%' and (t.assignee_id = :me or t.created_by = :me or exists (select 1 from cases c where c.id = t.case_id and " + MINE + ")) limit 5");
        q.put("Buscador general, documentos", "select d.id, d.name from documents d where d.deleted_at is null and (f_norm(d.name) like '%garcia%' or exists (select 1 from document_chunks ch where ch.document_id = d.id and ch.tsv @@ websearch_to_tsquery('public.es_unaccent', 'garcia'))) limit 5");
        q.put("Actividad reciente", "select x.id, k.reference, x.title, u.full_name from case_activities x join cases k on k.id = x.case_id left join users u on u.id = x.user_id where x.deleted_at is null and k.deleted_at is null order by x.created_at desc limit 8");
        q.put("Agenda del mes", "select x.id, x.title, k.reference from appointments x left join cases k on k.id = x.case_id where x.deleted_at is null and x.starts_at >= now() - interval '15 days' and x.starts_at < now() + interval '15 days' and x.user_id = :me");
        q.put("Fragmentos de documentos por texto", "select ch.id, d.name from document_chunks ch join documents d on d.id = ch.document_id where d.deleted_at is null and ch.tsv @@ websearch_to_tsquery('public.es_unaccent', 'penalización or 612') order by ts_rank_cd(ch.tsv, websearch_to_tsquery('public.es_unaccent', 'penalización or 612')) desc limit 60");
        StringBuilder out = new StringBuilder("# Planes de ejecución\n\nObtenidos con `loadtest/Evidence.java` y `EXPLAIN (ANALYZE, BUFFERS)`, como `folio_app` y con RLS activa. Cada consulta se ejecuta cinco veces y se muestra la mediana. «Antes» repone la política de V2 dentro de una transacción que se deshace.\n\n");
        StringBuilder plans = new StringBuilder();
        out.append("| Consulta | Antes, V2 (ms) | Ahora, V5 (ms) |\n|---|---|---|\n");
        try (Connection c = DriverManager.getConnection(URL, "postgres", "")) {
            String org, me;
            try (Statement s = c.createStatement(); var r = s.executeQuery("select m.org_id, m.user_id from memberships m join users u on u.id = m.user_id where u.email = 'diego@almenara.example' limit 1")) {
                r.next(); org = r.getString(1); me = r.getString(2);
            }
            for (var e : q.entrySet()) {
                Plan before = plan(c, e.getValue().replace(":me", "'" + me + "'"), org, me, true), after = plan(c, e.getValue().replace(":me", "'" + me + "'"), org, me, false);
                out.append("| ").append(e.getKey()).append(" | ").append(es(before.ms)).append(" | ").append(es(after.ms)).append(" |\n");
                plans.append("\n## ").append(e.getKey()).append("\n\n```sql\n").append(e.getValue()).append("\n```\n\nAntes:\n\n```text\n").append(before.text).append("```\n\nAhora:\n\n```text\n").append(after.text).append("```\n");
            }
            Files.writeString(Path.of(a[0], "integridad.md"), integrity(c, org), StandardCharsets.UTF_8);
        }
        Files.writeString(Path.of(a[0], "planes.md"), out.append(plans), StandardCharsets.UTF_8);
        System.out.println(out.substring(0, out.indexOf("\n## ")));
    }

    /** Lo que había antes de la carga sigue igual, lo escrito cuadra con las respuestas y no hay referencias rotas ni cruzadas. */
    static String integrity(Connection c, String org) throws Exception {
        StringBuilder b = new StringBuilder("# Integridad de los datos tras la carga\n\nGenerado con `loadtest/Evidence.java`. La carga solo escribe actuaciones y consultas al asistente. El volumen inicial es el de `loadtest/data.sql`.\n\n| Comprobación | Esperado | Encontrado | Resultado |\n|---|---|---|---|\n");
        String o = "org_id = '" + org + "'";
        row(b, "Clientes de la carga inicial", 5000, one(c, "select count(*) from clients where source = 'CARGA' and deleted_at is null and " + o));
        row(b, "Expedientes de la carga inicial", 8000, one(c, "select count(*) from cases where year = 2020 and deleted_at is null and " + o));
        row(b, "Actuaciones iniciales", 40000, one(c, "select count(*) from case_activities where title like 'Actuación %' and deleted_at is null and " + o));
        row(b, "Facturas de la serie C", 4000, one(c, "select count(*) from invoices where series = 'C' and " + o));
        row(b, "Fragmentos de documentos iniciales", 20000, one(c, "select count(*) from document_chunks where content like 'Cláusula %' and " + o));
        long written = 0, asked = 0;
        for (String p : System.getProperty("perfiles", "smoke,A,B,C,D,E").split(",")) {
            String log = Files.readString(Path.of("loadtest/results/" + p + ".log"), java.nio.charset.Charset.forName("windows-1252"));
            written += ok(log, "Registrar actuación");
            asked += ok(log, "Asistente (modo local)");
        }
        written(b, "Actuaciones registradas: respuestas 200 frente a filas", written, one(c, "select count(*) from case_activities where title = 'Llamada de seguimiento'"));
        written(b, "Consultas al asistente: respuestas 200 frente a conversaciones", asked, one(c, "select count(*) from ai_conversations where title like '¿Qué penalización se pactó en el encargo%'"));
        written(b, "Consultas al asistente frente a su registro", asked, one(c, "select count(*) from ai_requests where action = 'CONSULTA' and status = 'OK' and " + o));
        row(b, "Actuaciones de la carga sin persona, título o fecha", 0, one(c, "select count(*) from case_activities where title = 'Llamada de seguimiento' and (user_id is null or occurred_at is null)"));
        row(b, "Tareas abiertas sin responsable en la carga inicial", 0, one(c, "select count(*) from tasks where assignee_id is null and title like 'Tarea %' and " + o));
        row(b, "Referencias de expediente repetidas", 0, one(c, "select count(*) from (select org_id, reference from cases group by 1, 2 having count(*) > 1) x"));
        row(b, "Números de factura repetidos", 0, one(c, "select count(*) from (select org_id, full_number from invoices where full_number is not null group by 1, 2 having count(*) > 1) x"));
        row(b, "NIF de cliente repetidos", 0, one(c, "select count(*) from (select org_id, tax_id from clients where tax_id is not null and deleted_at is null group by 1, 2 having count(*) > 1) x"));
        row(b, "Datos de la carga en otro despacho", 0, one(c, "select count(*) from case_activities where title = 'Llamada de seguimiento' and org_id <> '" + org + "'"));
        long orphans = 0, crossed = 0, fks = 0, pairs = 0;
        try (Statement s = c.createStatement(); var r = s.executeQuery("""
                select k.conrelid::regclass::text, k.confrelid::regclass::text, string_agg(format('p.%I = t.%I', f.attname, a.attname), ' and ' order by x.i), string_agg(format('t.%I is not null', a.attname), ' and ' order by x.i),
                       exists (select 1 from pg_attribute where attrelid = k.conrelid and attname = 'org_id') and exists (select 1 from pg_attribute where attrelid = k.confrelid and attname = 'org_id' and attnotnull)
                from pg_constraint k cross join unnest(k.conkey, k.confkey) with ordinality x(c, f, i) join pg_attribute a on a.attrelid = k.conrelid and a.attnum = x.c join pg_attribute f on f.attrelid = k.confrelid and f.attnum = x.f
                where k.contype = 'f' and k.connamespace = 'public'::regnamespace group by k.oid, k.conrelid, k.confrelid""")) {
            while (r.next()) {
                fks++;
                orphans += one(c, "select count(*) from " + r.getString(1) + " t where " + r.getString(4) + " and not exists (select 1 from " + r.getString(2) + " p where " + r.getString(3) + ")");
                if (r.getBoolean(5)) {
                    pairs++;
                    crossed += one(c, "select count(*) from " + r.getString(1) + " t join " + r.getString(2) + " p on " + r.getString(3) + " where t.org_id is not null and p.org_id <> t.org_id");
                }
            }
        }
        row(b, "Filas huérfanas en " + fks + " claves foráneas", 0, orphans);
        row(b, "Referencias a otro despacho en " + pairs + " relaciones", 0, crossed);
        row(b, "Restricciones sin validar", 0, one(c, "select count(*) from pg_constraint where not convalidated and connamespace = 'public'::regnamespace"));
        row(b, "Interbloqueos desde el arranque", 0, one(c, "select deadlocks from pg_stat_database where datname = 'folio'"));
        row(b, "Bloqueos en espera al terminar", 0, one(c, "select count(*) from pg_locks where not granted"));
        b.append("\nTransacciones confirmadas desde el arranque: ").append(one(c, "select xact_commit from pg_stat_database where datname = 'folio'")).append("; deshechas: ").append(one(c, "select xact_rollback from pg_stat_database where datname = 'folio'")).append(". Conexiones de la aplicación al terminar: ").append(one(c, "select count(*) from pg_stat_activity where usename = 'folio_app'")).append(".\n");
        System.out.println(b);
        return b.toString();
    }

    /** Entre el último resumen de un perfil cortado y el corte aún se confirman unas pocas peticiones. */
    static void written(StringBuilder b, String what, long expected, long found) {
        if (CUT.isEmpty()) { row(b, what, expected, found); return; }
        b.append("| ").append(what).append(" | ").append(expected).append(" o algo más, por el corte de ").append(CUT).append(" | ").append(found).append(" | ").append(found >= expected && found - expected < 20 ? "Correcto" : "**DIFERENCIA**").append(" |\n");
    }

    static void row(StringBuilder b, String what, long expected, long found) {
        b.append("| ").append(what).append(" | ").append(expected).append(" | ").append(found).append(" | ").append(expected == found ? "Correcto" : "**DIFERENCIA**").append(" |\n");
    }

    static long one(Connection c, String sql) throws Exception {
        try (Statement s = c.createStatement(); var r = s.executeQuery(sql)) { r.next(); return r.getLong(1); }
    }

    /** Peticiones correctas de una operación según el último resumen de Gatling. */
    static long ok(String log, String name) {
        long n = 0;
        var m = java.util.regex.Pattern.compile("(?m)^> " + java.util.regex.Pattern.quote(name) + " +\\| +([\\d,]+) \\| +([\\d,]+|-) \\|").matcher(log);
        while (m.find()) n = m.group(2).equals("-") ? 0 : Long.parseLong(m.group(2).replace(",", ""));
        return n;
    }

    record Plan(double ms, String text) {}

    static Plan plan(Connection c, String sql, String org, String me, boolean old) throws Exception {
        c.setAutoCommit(false);
        try (Statement s = c.createStatement()) {
            if (old) for (String t : TABLES) s.execute("alter policy despacho on " + t + " using (org_id = (select app_org()) or (select app_system()))");
            s.execute("set local role folio_app");
            s.execute("select set_config('app.org_id', '" + org + "', true), set_config('app.user_id', '" + me + "', true), set_config('app.system', '', true)");
            java.util.List<Plan> runs = new java.util.ArrayList<>();
            for (int i = 0; i < 5; i++) {
                StringBuilder b = new StringBuilder();
                double ms = 0;
                try (var r = s.executeQuery("explain (analyze, buffers, costs off) " + sql)) {
                    while (r.next()) {
                        String l = r.getString(1);
                        b.append(l.length() > 220 ? l.substring(0, 220) + "…" : l).append('\n');
                        if (l.startsWith("Execution Time")) ms = Double.parseDouble(l.replaceAll("[^0-9.]", ""));
                    }
                }
                runs.add(new Plan(ms, b.toString()));
            }
            runs.sort(java.util.Comparator.comparingDouble(Plan::ms));
            return runs.get(2);
        } finally {
            c.rollback();
            c.setAutoCommit(true);
        }
    }

    static String es(double x) { return String.format(java.util.Locale.of("es"), "%.1f", x); }
}
