package folio;

import static io.gatling.javaapi.core.CoreDsl.*;
import static io.gatling.javaapi.http.HttpDsl.*;

import io.gatling.javaapi.core.ChainBuilder;
import io.gatling.javaapi.core.ClosedInjectionStep;
import io.gatling.javaapi.core.ScenarioBuilder;
import io.gatling.javaapi.core.Simulation;
import java.io.IOException;
import java.net.CookieManager;
import java.net.HttpCookie;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Jornada de trabajo de un despacho: consultas, búsquedas y altas, con pausas de lectura de 2 a 5 s.
 * -Dprofile=A|B|C|D|E|F|G|smoke. En A–E los usuarios virtuales comparten tres cuentas de Almenara; en F cada uno tiene la suya, con las cuotas normales.
 * G comprueba el límite del asistente: quien lo supera recibe 429 y los demás no lo notan.
 * funciones: cada persona tramita asuntos completos, con documentos, facturas, PDF, correo y asistente. limite: sube hasta 2.000 usuarios para ver dónde se rompe.
 * resistencia y caidas: mezcla de consultas y asuntos completos durante -Dminutos; en caidas, además, alguien para servicios a propósito.
 */
public class FolioSimulation extends Simulation {
    private static final String BASE = System.getProperty("baseUrl", "http://localhost:8080");
    private static final String METRICS = System.getProperty("metricsUrl", "http://127.0.0.1:8081/actuator/prometheus");
    private static final String PROFILE = System.getProperty("profile", "smoke");
    private static final String PASSWORD = System.getenv().getOrDefault("DEMO_PASSWORD", "Folio-Demo-2026");
    private static final Path OUT = Path.of("results", PROFILE + ".md");
    private static final HttpClient CLIENT = HttpClient.newHttpClient();

    private final List<Map<String, Object>> accounts = new ArrayList<>();
    private final List<double[]> samples = new ArrayList<>();
    private volatile boolean running = true;

    // ---------- Pasos ----------

    private static ChainBuilder read(String name, String url) {
        return exec(http(name).get(url).check(status().is(200)));
    }

    private static final ChainBuilder OPEN_CASE = exec(http("Lista de expedientes").get("/api/cases?page=#{page}&size=25").check(status().is(200), jsonPath("$.items[*].id").findRandom().saveAs("caseId"))).pause(1, 3)
            .exec(http("Expediente").get("/api/cases/#{caseId}").check(status().is(200))).exec(http("Bitácora").get("/api/cases/#{caseId}/activities").check(status().is(200)));

    private final ChainBuilder work = exec(s -> s.set("page", (int) (Math.random() * s.getInt("pages"))).set("word", WORDS[(int) (Math.random() * WORDS.length)]).set("n", (int) (Math.random() * 8000)))
            .randomSwitch().on(
                    percent(12).then(read("Inicio", "/api/dashboard")),
                    percent(20).then(exec(OPEN_CASE)),
                    percent(9).then(read("Lista de clientes", "/api/clients?page=#{page}&size=25")),
                    percent(8).then(read("Buscar clientes", "/api/clients?q=#{word}")),
                    percent(8).then(read("Buscador general", "/api/search?q=#{word}")),
                    percent(8).then(read("Agenda del mes", "/api/agenda?from=" + LocalDate.now().withDayOfMonth(1) + "&to=" + LocalDate.now().withDayOfMonth(1).plusDays(41))),
                    percent(7).then(read("Plazos", "/api/deadlines?size=25")),
                    percent(7).then(read("Tareas", "/api/tasks?size=25")),
                    percent(6).then(read("Documentos", "/api/documents?page=#{page}&size=25")),
                    percent(3).then(exec(http("Asistente (modo local)").post("/api/ai/ask").body(StringBody("{\"message\":\"¿Qué penalización se pactó en el encargo #{n}?\"}")).asJson().check(status().is(200)))),
                    percent(12).then(exec(OPEN_CASE).pause(1, 3).exec(http("Registrar actuación").post("/api/cases/#{caseId}/activities").body(StringBody("{\"type\":\"LLAMADA\",\"title\":\"Llamada de seguimiento\",\"visibility\":\"INTERNA\"}")).asJson().check(status().is(200)))));

    private static final String[] WORDS = {"garcia", "lopez", "molina", "ruiz", "despido", "herencia", "torres", "valdemar", "castro", "juzgado", "2020/01234", "612"};

    private final ScenarioBuilder day = scenario("Jornada").exec(s -> {
        Map<String, Object> a = accounts.get((int) (s.userId() % accounts.size()));
        return s.setAll(a);
    }).exec(addCookie(Cookie("FOLIO_SESSION", "#{session}")), addCookie(Cookie("XSRF-TOKEN", "#{xsrf}"))).forever().on(exec(work).pause(2, 5));

    private static ChainBuilder ask(String name, int expected) {
        return exec(http(name).post("/api/ai/ask").body(StringBody("{\"message\":\"¿Qué penalización se pactó en el encargo 77?\"}")).asJson().check(status().is(expected)));
    }

    /** Una persona hace 30 preguntas seguidas: 20 respondidas y 10 rechazadas. Lo demás le sigue funcionando. */
    private final ScenarioBuilder limit = scenario("Quien se excede").exec(s -> s.setAll(accounts.getFirst()))
            .exec(addCookie(Cookie("FOLIO_SESSION", "#{session}")), addCookie(Cookie("XSRF-TOKEN", "#{xsrf}")))
            .repeat(20).on(ask("Dentro del límite", 200)).repeat(10).on(ask("Por encima del límite", 429)).exec(read("Otra pantalla tras el límite", "/api/tasks?size=25"));
    private final ScenarioBuilder others = scenario("Los demás").exec(s -> s.setAll(accounts.get((int) (1 + s.userId() % (accounts.size() - 1)))))
            .exec(addCookie(Cookie("FOLIO_SESSION", "#{session}")), addCookie(Cookie("XSRF-TOKEN", "#{xsrf}"))).repeat(5).on(ask("Otra persona a la vez", 200).pause(1));

    // ---------- Un asunto de principio a fin ----------

    private static String mark() {
        return java.util.concurrent.ThreadLocalRandom.current().ints(10, 'a', 'z' + 1).collect(StringBuilder::new, StringBuilder::appendCodePoint, StringBuilder::append).toString();
    }

    private static ChainBuilder send(String name, String url, String body) {
        return exec(http(name).post(url).body(StringBody(body)).asJson().check(status().is(200)));
    }

    private static ChainBuilder create(String name, String url, String body, String save) {
        return exec(http(name).post(url).body(StringBody(body)).asJson().check(status().is(200), jsonPath("$.id").saveAs(save))).exitHereIfFailed();
    }

    private static final String TODAY = LocalDate.now().toString();
    private static final String PARAGRAPH = "Las partes acuerdan el pago fraccionado, la entrega de la documentación y la resolución por incumplimiento. ";
    /** Empieza en un punto al azar: si dos pruebas repitieran NIF, la aplicación los rechazaría por duplicados. */
    private static final java.util.concurrent.atomic.AtomicLong DNI = new java.util.concurrent.atomic.AtomicLong(java.util.concurrent.ThreadLocalRandom.current().nextLong(10_000_000, 90_000_000));

    private static final ChainBuilder MATTER = exec(s -> {
        String m = mark();
        long n = DNI.incrementAndGet();
        return s.set("mark", m).set("last", mark() + " " + mark()).set("nif", String.format("%08d", n) + "TRWAGMYFPDXBNJZSQVHLCKE".charAt((int) (n % 23)))
                .set("text", "Contrato " + m + ". La cláusula penal asciende a 1.200 euros por cada mes de retraso.\n" + PARAGRAPH.repeat(500));
    })
            .exec(create("Alta de cliente", "/api/clients", "{\"kind\":\"PERSONA_FISICA\",\"firstName\":\"#{mark}\",\"lastName\":\"#{last}\",\"taxId\":\"#{nif}\",\"email\":\"#{mark}@carga.example\",\"address\":\"Calle Inventada 1\",\"city\":\"Madrid\"}", "client"))
            .exec(create("Alta de expediente", "/api/cases", "{\"title\":\"Asunto #{mark}\",\"clientId\":\"#{client}\",\"areaId\":\"#{area}\",\"responsibleId\":\"#{user}\"}", "caseId")).pause(1)
            .exec(http("Subir documento de 50 KB").post("/api/documents").bodyPart(StringBodyPart("meta", "{\"name\":\"Contrato #{mark}\",\"category\":\"CONTRATO\",\"caseId\":\"#{caseId}\"}").contentType("application/json"))
                    .bodyPart(StringBodyPart("file", "#{text}").fileName("contrato.txt").contentType("text/plain")).check(status().is(200), jsonPath("$.id").saveAs("doc"))).exitHereIfFailed()
            .exec(http("Enlace de descarga").post("/api/documents/#{doc}/link").body(StringBody("{\"versionNo\":1,\"inline\":false}")).asJson().check(status().is(200), jsonPath("$.url").saveAs("url"))).exitHereIfFailed()
            .exec(http("Descargar y comparar").get("#{url}").check(status().is(200), bodyString().is(s -> s.getString("text")))).pause(1)
            .exec(create("Calcular y crear plazo", "/api/deadlines", "{\"caseId\":\"#{caseId}\",\"title\":\"Apelación\",\"calculation\":{\"ruleId\":\"#{rule}\",\"notifiedOn\":\"" + TODAY + "\"}}", "deadline"))
            .exec(send("Confirmar plazo", "/api/deadlines/#{deadline}/confirm", "{}"))
            .exec(create("Crear tarea", "/api/tasks", "{\"title\":\"Tarea #{mark}\",\"caseId\":\"#{caseId}\",\"priority\":\"MEDIA\"}", "task"))
            .exec(create("Crear cita", "/api/appointments", "{\"title\":\"Reunión #{mark}\",\"type\":\"REUNION\",\"startsAt\":\"" + TODAY + "T10:00:00Z\",\"caseId\":\"#{caseId}\"}", "date")).pause(1)
            .exec(create("Registrar horas", "/api/time-entries", "{\"caseId\":\"#{caseId}\",\"workedOn\":\"" + TODAY + "\",\"minutes\":90,\"activityType\":\"Estudio\",\"rate\":120,\"billable\":true}", "time"))
            .exec(create("Registrar suplido", "/api/expenses", "{\"caseId\":\"#{caseId}\",\"kind\":\"TASA\",\"treatment\":\"SUPLIDO\",\"description\":\"Burofax\",\"incurredOn\":\"" + TODAY + "\",\"amount\":34.10,\"billable\":true}", "expense"))
            .exec(create("Preparar factura", "/api/invoices/from-case", "{\"caseId\":\"#{caseId}\",\"timeEntryIds\":[\"#{time}\"],\"expenseIds\":[\"#{expense}\"]}", "invoice"))
            .exec(http("Emitir factura").post("/api/invoices/#{invoice}/issue").body(StringBody("{}")).asJson().check(status().is(200))).exitHereIfFailed()
            // El mismo cobro llega dos veces, como con un doble clic: solo debe contar uno.
            .exec(http("Cobro").post("/api/invoices/#{invoice}/payments").body(StringBody("{\"amount\":100,\"method\":\"TRANSFERENCIA\",\"paidOn\":\"" + TODAY + "\",\"idempotencyKey\":\"#{invoice}\"}")).asJson().check(status().is(200))
                    .resources(http("Cobro repetido").post("/api/invoices/#{invoice}/payments").body(StringBody("{\"amount\":100,\"method\":\"TRANSFERENCIA\",\"paidOn\":\"" + TODAY + "\",\"idempotencyKey\":\"#{invoice}\"}")).asJson().check(status().in(200, 409))))
            .exec(http("Factura en PDF").get("/api/invoices/#{invoice}/export?format=pdf").check(status().is(200), substring("%PDF").exists())).pause(1)
            .exec(http("Asistente sobre el expediente").post("/api/ai/ask").body(StringBody("{\"caseId\":\"#{caseId}\",\"message\":\"¿Qué dice la cláusula penal del contrato?\"}")).asJson().check(status().is(200)))
            .exec(send("Resumen del expediente", "/api/ai/cases/#{caseId}/summary", "{}"))
            .exec(create("Preparar mensaje", "/api/threads", "{\"channel\":\"EMAIL\",\"subject\":\"Estado #{mark}\",\"clientId\":\"#{client}\",\"caseId\":\"#{caseId}\"}", "thread"))
            .exec(create("Escribir mensaje", "/api/threads/#{thread}/messages", "{\"body\":\"Le esperamos el martes.\",\"documentIds\":[\"#{doc}\"]}", "message"))
            .exec(http("Enviar correo con adjunto").post("/api/messages/#{message}/send").body(StringBody("{}")).asJson().check(status().is(200), jsonPath("$.status").is("ENVIADO")))
            .exec(http("Encontrar al cliente").get("/api/clients?q=#{mark}").check(status().is(200), jsonPath("$.total").is("1")))
            .exec(http("Informe económico en PDF").get("/api/reports/economica/export?from=" + LocalDate.now().withDayOfYear(1) + "&to=" + TODAY + "&format=pdf").check(status().is(200), substring("%PDF").exists()));

    private final ScenarioBuilder matters = scenario("Asuntos completos").exec(s -> {
        // Emitir facturas y sacar informes exige un papel con todos los permisos.
        List<Map<String, Object>> all = accounts.stream().filter(a -> Integer.valueOf(40).equals(a.get("pages"))).toList();
        return s.setAll(all.get((int) (s.userId() % all.size())));
    })
            .exec(addCookie(Cookie("FOLIO_SESSION", "#{session}")), addCookie(Cookie("XSRF-TOKEN", "#{xsrf}")))
            .exec(http("Catálogos").get("/api/catalogs").check(jsonPath("$.areas[0].id").saveAs("area"))).exec(http("Reglas de plazo").get("/api/deadline-rules").check(jsonPath("$[?(@.code=='LEC_APELACION')].id").saveAs("rule")))
            .forever().on(exec(MATTER).pause(1, 3));

    private static final int MINUTES = Integer.getInteger("minutos", 10);

    {
        ClosedInjectionStep[] steps = switch (PROFILE) {
            case "A" -> hold(25, 600);
            case "B" -> hold(50, 600);
            case "C" -> hold(100, 600);
            case "D" -> spikes(100, 200, 300, 400, 500, 600);
            case "E" -> hold(50, 1800);
            case "F" -> spikes(100, 200, 300, 400, 500, 600);
            case "corta" -> hold(100, 120);
            case "funciones" -> stairs(40, 5, 10, 20, 40, 60);
            case "limite" -> stairs(30, 200, 400, 600, 800, 1000, 1500, 2000);
            case "resistencia", "caidas" -> hold(60, MINUTES * 60);
            default -> hold(20, 40);
        };
        Duration total = switch (PROFILE) {
            case "A", "B", "C" -> Duration.ofSeconds(630);
            case "D", "F" -> Duration.ofSeconds(480);
            case "E" -> Duration.ofSeconds(1830);
            case "corta" -> Duration.ofSeconds(130);
            case "funciones" -> Duration.ofSeconds(250);
            case "limite" -> Duration.ofSeconds(280);
            case "resistencia", "caidas" -> Duration.ofSeconds(10 + MINUTES * 60L);
            default -> Duration.ofSeconds(50);
        };
        setUp(switch (PROFILE) {
            case "G" -> List.of(limit.injectOpen(atOnceUsers(1)), others.injectOpen(atOnceUsers(20)));
            case "funciones" -> List.of(matters.injectClosed(steps));
            case "resistencia", "caidas" -> List.of(day.injectClosed(steps), matters.injectClosed(hold(10, MINUTES * 60)));
            default -> List.of(day.injectClosed(steps));
        }).maxDuration(total)
                .protocols(http.baseUrl(BASE).acceptHeader("application/json").header("X-XSRF-TOKEN", "#{xsrf}").acceptEncodingHeader("gzip").shareConnections())
                .slos(slo.requests().responseTime().percentile(95).lt(500), slo.requests().responseTime().percentile(99).lt(1500), slo.requests().errorRatio().lt(1));
    }

    /** Picos crecientes de 45 segundos, con vuelta a 20 usuarios entre uno y otro para ver si el sistema se recupera. */
    private static ClosedInjectionStep[] spikes(int... peaks) {
        List<ClosedInjectionStep> l = new ArrayList<>();
        for (int p : peaks) l.addAll(List.of(constantConcurrentUsers(20).during(15), rampConcurrentUsers(20).to(p).during(10), constantConcurrentUsers(p).during(45), rampConcurrentUsers(p).to(20).during(5)));
        return l.toArray(ClosedInjectionStep[]::new);
    }

    /** Escalones cada vez más altos, sin descanso entre ellos. */
    private static ClosedInjectionStep[] stairs(int seconds, int... levels) {
        List<ClosedInjectionStep> l = new ArrayList<>();
        int before = 1;
        for (int n : levels) {
            l.addAll(List.of(rampConcurrentUsers(before).to(n).during(8), constantConcurrentUsers(n).during(seconds)));
            before = n;
        }
        return l.toArray(ClosedInjectionStep[]::new);
    }

    private static ClosedInjectionStep[] hold(int users, int seconds) {
        return new ClosedInjectionStep[] {rampConcurrentUsers(1).to(users).during(10), constantConcurrentUsers(users).during(seconds)};
    }

    // ---------- Sesiones, métricas del servidor y consultas lentas ----------

    @Override
    public void before() {
        if (List.of("F", "G", "funciones", "limite", "resistencia", "caidas").contains(PROFILE)) ownAccounts();
        else for (String u : new String[] {"marta", "diego", "lucia", "raul", "nora"}) accounts.add(login(u + "@almenara.example"));
        // Todas las cuentas deben poder con todos los pasos: se quedan solo las que ven expedientes completos.
        accounts.removeIf(a -> List.of("raul", "nora").contains(String.valueOf(a.get("user"))));
        sql("select pg_stat_statements_reset()");
        Thread t = new Thread(() -> {
            while (running) {
                try {
                    String m = CLIENT.send(HttpRequest.newBuilder(URI.create(METRICS)).build(), HttpResponse.BodyHandlers.ofString()).body();
                    synchronized (samples) {
                        samples.add(new double[] {sum(m, "process_cpu_usage"), sum(m, "system_cpu_usage"), sum(m, "jvm_memory_used_bytes{area=\"heap\""), sum(m, "hikaricp_connections_active"), sum(m, "hikaricp_connections_pending"), sum(m, "jvm_threads_live_threads"), sum(m, "jvm_gc_pause_seconds_sum"), sum(m, "hikaricp_connections_timeout_total"), System.currentTimeMillis()});
                    }
                    Thread.sleep(2000);
                } catch (IOException e) {
                    System.err.println("Sin métricas: " + e.getMessage());
                } catch (InterruptedException e) {
                    return;
                }
            }
        });
        t.setDaemon(true);
        t.start();
    }

    @Override
    public void after() {
        running = false;
        StringBuilder b = new StringBuilder("# Perfil " + PROFILE + ", " + LocalDate.now() + " " + LocalTime.now().withNano(0) + "\n\n| Servidor | Media | P95 | Máximo |\n|---|---|---|---|\n");
        String[] names = {"CPU de la aplicación (%)", "CPU del equipo (%)", "Memoria heap usada (MB)", "Conexiones activas a la base de datos", "Peticiones esperando conexión", "Hilos vivos"};
        double[] scale = {100, 100, 1 / 1048576d, 1, 1, 1};
        synchronized (samples) {
            for (int i = 0; i < names.length; i++) {
                int k = i;
                double[] v = samples.stream().mapToDouble(x -> x[k] * scale[k]).sorted().toArray();
                if (v.length > 0) b.append(String.format("| %s | %.1f | %.1f | %.1f |%n", names[i], java.util.Arrays.stream(v).average().orElse(0), v[(int) (v.length * .95)], v[v.length - 1]));
            }
            if (!samples.isEmpty()) b.append(String.format("%nPausas del recolector durante la prueba: %.2f s. Muestras: %d, cada 2 s.%n", samples.getLast()[6] - samples.getFirst()[6], samples.size()));
        }
        StringBuilder csv = new StringBuilder("epoch_ms,cpu_app,cpu_equipo,heap_mb,conexiones_activas,conexiones_en_espera,hilos,gc_acumulado_s,esperas_agotadas\n");
        synchronized (samples) {
            for (double[] x : samples) csv.append(String.format(java.util.Locale.ROOT, "%.0f,%.4f,%.4f,%.1f,%.0f,%.0f,%.0f,%.3f,%.0f%n", x[8], x[0], x[1], x[2] / 1048576, x[3], x[4], x[5], x[6], x[7]));
        }
        b.append("\n## Consultas con más tiempo total\n\n| Llamadas | Media (ms) | Máx. (ms) | Total (s) | Consulta |\n|---|---|---|---|---|\n");
        for (String[] r : sql("select calls, round(mean_exec_time::numeric, 1), round(max_exec_time::numeric, 1), round(total_exec_time::numeric / 1000, 1), left(regexp_replace(query, '\\s+', ' ', 'g'), 190) from pg_stat_statements where dbid = (select oid from pg_database where datname = 'folio') order by total_exec_time desc limit 12"))
            b.append("| ").append(String.join(" | ", r).replace("| select", "| `select").replace("| with", "| `with").replace("| insert", "| `insert")).append(" |\n");
        try {
            Files.createDirectories(OUT.getParent());
            Files.writeString(OUT, b);
            Files.writeString(OUT.resolveSibling(PROFILE + "-servidor.csv"), csv);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        System.out.println(b);
    }

    private static Map<String, Object> login(String email) {
        try {
            CookieManager jar = new CookieManager();
            HttpClient c = HttpClient.newBuilder().cookieHandler(jar).build();
            c.send(HttpRequest.newBuilder(URI.create(BASE + "/api/auth/session")).build(), HttpResponse.BodyHandlers.discarding());
            String xsrf = cookie(jar, "XSRF-TOKEN");
            HttpResponse<String> r = c.send(HttpRequest.newBuilder(URI.create(BASE + "/api/auth/login")).header("Content-Type", "application/json").header("X-XSRF-TOKEN", xsrf)
                    .POST(HttpRequest.BodyPublishers.ofString("{\"email\":\"" + email + "\",\"password\":\"" + PASSWORD + "\"}")).build(), HttpResponse.BodyHandlers.ofString());
            if (r.statusCode() != 200) throw new IllegalStateException("No se puede entrar como " + email + ": " + r.body());
            return Map.of("user", email.split("@")[0], "session", cookie(jar, "FOLIO_SESSION"), "xsrf", cookie(jar, "XSRF-TOKEN"), "pages", 40);
        } catch (IOException | InterruptedException e) {
            throw new IllegalStateException(e);
        }
    }

    /** 600 personas inventadas, una de cada diez con acceso a todo y el resto con 75 expedientes. Las sesiones se crean en la base local para no topar con el límite de accesos. */
    private void ownAccounts() {
        sql("""
                with o as (select m.org_id id from memberships m join users u on u.id = m.user_id where u.email = 'diego@almenara.example' limit 1),
                     n as (insert into users (email, full_name, email_verified_at) select 'carga' || g || '@carga.example', 'Persona ' || g, now() from generate_series(1, 600) g on conflict do nothing returning id, email),
                     m as (insert into memberships (org_id, user_id, role_id) select o.id, n.id, r.id from n, o join roles r on r.org_id = o.id where r.code = case when right(n.email, 15) = '0@carga.example' then 'ADMIN' else 'ABOGADO' end returning user_id)
                select count(*) from m""");
        sql("""
                with p as (select m.org_id, m.user_id, substring(u.email from 6 for position('@' in u.email) - 6)::int g from memberships m join users u on u.id = m.user_id where u.email like '%@carga.example'),
                     k as (insert into case_lawyers (org_id, case_id, user_id) select p.org_id, c.id, p.user_id from p join cases c on c.org_id = p.org_id and c.year = 2020 and (c.number + p.g * 13) % 107 = 0 on conflict do nothing returning 1)
                select count(*) from k""");
        sql("analyze case_lawyers");
        for (String[] r : sql("""
                with t as (select m.org_id, m.user_id, r.code, gen_random_uuid()::text || gen_random_uuid() as token from memberships m join users u on u.id = m.user_id join roles r on r.id = m.role_id where u.email like '%@carga.example'),
                     s as (insert into sessions (token_hash, user_id, org_id, expires_at) select encode(sha256(token::bytea), 'hex'), user_id, org_id, now() + interval '2 hours' from t returning 1)
                select t.user_id, t.token, t.code from t, (select count(*) from s) x"""))
            accounts.add(Map.of("user", r[0], "session", r[1], "xsrf", java.util.UUID.randomUUID().toString(), "pages", "ADMIN".equals(r[2]) ? 40 : 3));
        if (accounts.size() != 600) throw new IllegalStateException("Faltan cuentas: " + accounts.size());
    }

    private static String cookie(CookieManager jar, String name) {
        return jar.getCookieStore().getCookies().stream().filter(c -> c.getName().equals(name)).map(HttpCookie::getValue).findFirst().orElse("");
    }

    private static double sum(String metrics, String prefix) {
        double t = 0;
        Matcher m = Pattern.compile("(?m)^" + Pattern.quote(prefix) + "[^\\n]* ([\\d.E+-]+)$").matcher(metrics);
        while (m.find()) t += Double.parseDouble(m.group(1));
        return t;
    }

    /** Solo contra la base de datos local de desarrollo. */
    private static List<String[]> sql(String q) {
        List<String[]> out = new ArrayList<>();
        try (var c = DriverManager.getConnection(System.getProperty("pgUrl", "jdbc:postgresql://localhost:54329/folio"), "postgres", System.getenv().getOrDefault("PGPASSWORD", "")); var st = c.createStatement(); var rs = st.executeQuery(q)) {
            while (rs.next()) {
                String[] r = new String[rs.getMetaData().getColumnCount()];
                for (int i = 0; i < r.length; i++) r[i] = String.valueOf(rs.getString(i + 1)).replace("|", "\\|");
                out.add(r);
            }
        } catch (java.sql.SQLException e) {
            System.err.println("Sin estadísticas de la base de datos: " + e.getMessage());
        }
        return out;
    }
}
