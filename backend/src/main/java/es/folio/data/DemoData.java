package es.folio.data;

import es.folio.agenda.AppointmentService;
import es.folio.agenda.DeadlineCalculator.Mode;
import es.folio.agenda.DeadlineService;
import es.folio.agenda.TaskService;
import es.folio.billing.BillingService;
import es.folio.billing.BillingService.LineInput;
import es.folio.billing.TimeService;
import es.folio.cases.CaseService;
import es.folio.common.Db;
import es.folio.crm.ClientService;
import es.folio.crm.ConflictService;
import es.folio.documents.DocumentService;
import es.folio.documents.Exporter;
import es.folio.identity.OrgProvisioner;
import es.folio.security.Auth;
import es.folio.security.CurrentUser;
import es.folio.security.Permissions;
import es.folio.tenant.TenantContext;
import es.folio.tenant.TenantRunner;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import javax.imageio.ImageIO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * Despachos de demostración. Personas, empresas, NIF, teléfonos y asuntos son inventados: los NIF usan
 * el rango 0000xxxx y los correos el dominio reservado .example. Se crean con los mismos servicios que
 * usa la aplicación, así que cumplen sus reglas. Solo actúa con SEED_DEMO=true y la base vacía.
 */
@Slf4j
@Component
@Order(100)
@RequiredArgsConstructor
@ConditionalOnProperty(name = "folio.seed-demo", havingValue = "true")
class DemoData implements ApplicationRunner {
    private final Db db;
    private final TenantRunner tenants;
    private final OrgProvisioner provisioner;
    private final PasswordEncoder encoder;
    private final ClientService clients;
    private final CaseService cases;
    private final ConflictService conflicts;
    private final DocumentService documents;
    private final DeadlineService deadlines;
    private final TaskService tasks;
    private final AppointmentService appointments;
    private final BillingService billing;
    private final TimeService time;
    private final es.folio.agenda.NoticeController notices;
    @Value("${DEMO_PASSWORD:}")
    private String password;

    private final LocalDate today = LocalDate.now();
    private int people;
    private int companies;

    /** Datos de un despacho en construcción. */
    private static final class Firm {
        UUID org;
        String name;
        final Map<String, CurrentUser> users = new LinkedHashMap<>();
        final List<UUID> clients = new ArrayList<>();
        final List<UUID> cases = new ArrayList<>();
        final Map<String, UUID> areas = new LinkedHashMap<>();
        final Map<String, UUID> statuses = new LinkedHashMap<>();
    }

    @Override
    public void run(ApplicationArguments args) throws IOException {
        if (tenants.asSystem(() -> db.count("select count(*) from users")) > 0) return;
        if (password.length() < 12) {
            log.warn("SEED_DEMO está activo pero falta DEMO_PASSWORD (mínimo 12 caracteres): no se cargan datos de demostración");
            return;
        }
        long start = System.currentTimeMillis();
        String hash = encoder.encode(password);
        almenara(hash);
        levante(hash);
        norte(hash);
        log.info("Datos de demostración cargados en {} ms", System.currentTimeMillis() - start);
    }

    // ---------- Infraestructura ----------
    private Firm firm(String name, String city, String region, String address, String cp, String phone, String domain) {
        Firm f = new Firm();
        f.name = name;
        f.org = provisioner.create(name, city, region);
        tenants.runInOrg(f.org, null, () -> {
            db.run("update organizations set legal_name = :l, tax_id = :t, address = :a, postal_code = :cp, province = :c, phone = :p, email = :e, iban = 'ES0000000000000000000000' where id = :o", "l", name + ", S.L.P.", "t", cif(), "a", address, "cp", cp, "c", city, "p", phone, "e", "despacho@" + domain, "o", f.org);
            db.maps("select id, name from practice_areas").forEach(a -> f.areas.put((String) a.get("name"), (UUID) a.get("id")));
            db.maps("select id, name from case_statuses").forEach(a -> f.statuses.put((String) a.get("name"), (UUID) a.get("id")));
        });
        return f;
    }

    private CurrentUser user(Firm f, String key, String name, String email, String role, String job, int rate, String color, UUID client, String hash) {
        UUID id = tenants.asSystem(() -> db.one(UUID.class, "select id from users where email = :e", "e", email).orElseGet(() -> db.insert("insert into users (email, full_name, password_hash, email_verified_at) values (:e, :n, :h, now())", "e", email, "n", name, "h", hash)));
        UUID roleId = provisioner.role(f.org, role);
        tenants.runInOrg(f.org, id, () -> db.run("insert into memberships (user_id, role_id, client_id, job_title, hourly_rate, color) values (:u, :r, :c, :j, :h, :co)", "u", id, "r", roleId, "c", client, "j", job, "h", rate == 0 ? null : BigDecimal.valueOf(rate), "co", color));
        CurrentUser u = new CurrentUser(id, f.org, null, name, email, role, roleId, client, new HashSet<>(Permissions.ROLES.stream().filter(r -> r.code().equals(role)).findFirst().orElseThrow().permissions()), "WEB", null);
        f.users.put(key, u);
        return u;
    }

    private <T> T as(Firm f, String key, Supplier<T> work) {
        CurrentUser u = f.users.get(key);
        return TenantContext.call(new TenantContext.Scope(f.org, u.userId(), false), () -> Auth.as(u, work));
    }

    private void act(Firm f, String key, Runnable work) {
        as(f, key, () -> {
            work.run();
            return null;
        });
    }

    private String nif() {
        int n = 1000 + ++people * 7;
        return String.format("%08d", n) + "TRWAGMYFPDXBNJZSQVHLCKE".charAt(n % 23);
    }

    private String cif() {
        String d = String.format("%07d", 1000 + ++companies * 11);
        int sum = 0;
        for (int i = 0; i < 7; i++) {
            int x = d.charAt(i) - '0';
            if (i % 2 == 0) x = x * 2 / 10 + x * 2 % 10;
            sum += x;
        }
        return "B" + d + (10 - sum % 10) % 10;
    }

    private String phone() {
        return "600 000 " + String.format("%03d", 100 + people * 3 + companies);
    }

    private void person(Firm f, String by, String first, String last, String city, String source, int daysAgo) {
        String mail = java.text.Normalizer.normalize((first + "." + last.split(" ")[0]).toLowerCase(), java.text.Normalizer.Form.NFD).replaceAll("[^a-z.]", "") + "@correo.example";
        f.clients.add(as(f, by, () -> clients.createImported(new ClientService.Input("PERSONA_FISICA", first, last, null, nif(), null, phone(), mail, "Calle Inventada, " + (people % 40 + 1), "00000", city, city, "España", "ACTIVO", today.minusDays(daysAgo), source, null, null, "EMAIL", today.minusDays(daysAgo), false, null, null)).getId()));
    }

    private void company(Firm f, String by, String name, String city, String source, int daysAgo) {
        String mail = "administracion@" + java.text.Normalizer.normalize(name.split(",")[0].toLowerCase(), java.text.Normalizer.Form.NFD).replaceAll("[^a-z]", "") + ".example";
        f.clients.add(as(f, by, () -> clients.createImported(new ClientService.Input("PERSONA_JURIDICA", null, null, name, cif(), null, phone(), mail, "Polígono Ficticio, nave " + (companies % 30 + 1), "00000", city, city, "España", "ACTIVO", today.minusDays(daysAgo), source, null, null, "EMAIL", today.minusDays(daysAgo), false, null, null)).getId()));
    }

    private UUID kase(Firm f, String by, int client, String area, String title, String status, int daysAgo, String procedure, String court, String autos, String fee, int amount, boolean portal, String opponent, String... team) {
        UUID id = as(f, by, () -> cases.createImported(new CaseService.Input(title, f.clients.get(client), f.areas.get(area), procedure, null, null, null, court, null, autos, null, today.minusDays(daysAgo), f.users.get(by).userId(), java.util.Arrays.stream(team).map(t -> f.users.get(t).userId()).toList(), fee, amount == 0 ? null : BigDecimal.valueOf(amount), null, null, portal, null, null, null, null), null).getId());
        if (opponent != null) act(f, by, () -> cases.addParty(id, new CaseService.Party(null, "CONTRARIO", opponent, null, null, null, null, null)));
        if (!status.equals("Abierto")) act(f, by, () -> {
            cases.changeStatus(id, f.statuses.get(status), null, true);
            // El cambio se fecha dentro de la vida del asunto: si no, todos serían de hoy y taparían la actividad de verdad.
            Instant when = at(-daysAgo * 2 / 3, 13, 0);
            db.run("update case_status_history set changed_at = :w where case_id = :c", "w", when, "c", id);
            db.run("update case_activities set occurred_at = :w where case_id = :c and type = 'CAMBIO_ESTADO'", "w", when, "c", id);
        });
        f.cases.add(id);
        return id;
    }

    private void log(Firm f, String by, UUID kase, String type, String title, String text, int daysAgo, boolean visible) {
        act(f, by, () -> cases.addActivity(kase, new CaseService.ActivityInput(type, at(-daysAgo, 11, 30), title, text, visible ? "CLIENTE" : "INTERNA", null, null)));
    }

    private Instant at(int days, int hour, int minute) {
        return today.plusDays(days).atTime(LocalTime.of(hour, minute)).atZone(ZoneId.of("Europe/Madrid")).toInstant();
    }

    private UUID doc(Firm f, String by, UUID kase, String name, String category, String visibility, List<UUID> allowed, String... paragraphs) {
        Exporter.Doc d = new Exporter.Doc(name, List.of(), List.of(), List.of(), List.of(paragraphs), List.of(), List.of(), List.of("Documento ficticio creado para la demostración."));
        return as(f, by, () -> documents.upload(new DocumentService.Meta(name, category, List.of(), visibility, null, kase, allowed, null), name + ".pdf", Exporter.pdf(d), "SUBIDA"));
    }

    private UUID deadline(Firm f, String by, UUID kase, String title, String rule, int notifiedDaysAgo, String state, UUID source) {
        return as(f, by, () -> {
            UUID ruleId = db.one(UUID.class, "select id from deadline_rules where code = :c", "c", rule).orElseThrow();
            UUID id = deadlines.create(new DeadlineService.Input(kase, title, new DeadlineService.CalcRequest(ruleId, today.minusDays(notifiedDaysAgo), Mode.DIRECTA, null, null, null), null, null, null, null, source, "MANUAL", null));
            if (!state.equals("PROPUESTO")) deadlines.confirm(id);
            if (state.equals("CUMPLIDO")) deadlines.complete(id);
            return id;
        });
    }

    private void due(Firm f, String by, UUID kase, String title, int inDays, boolean confirm) {
        act(f, by, () -> {
            UUID id = deadlines.create(new DeadlineService.Input(kase, title, null, today.plusDays(inDays), null, null, "Fecha fijada por el órgano o por acuerdo entre las partes", null, "MANUAL", null));
            if (confirm) deadlines.confirm(id);
        });
    }

    private void task(Firm f, String by, UUID kase, String title, String who, String priority, String status, Integer inDays) {
        act(f, by, () -> tasks.create(new TaskService.Input(title, null, kase, null, f.users.get(who).userId(), List.of(), priority, status, inDays == null ? null : today.plusDays(inDays), List.of(), null)));
    }

    private void meet(Firm f, String by, UUID kase, String title, String type, int inDays, int hour, int minutes, String place, boolean visible) {
        act(f, by, () -> appointments.create(new AppointmentService.Input(title, type, at(inDays, hour, 0), at(inDays, hour, 0).plusSeconds(minutes * 60L), place, kase, null, f.users.get(by).userId(), null, visible, "PROGRAMADA", null)));
    }

    private static LineInput line(String kind, String text, double qty, double price) {
        return new LineInput(kind, text, BigDecimal.valueOf(qty), BigDecimal.valueOf(price), null, kind.equals("SUPLIDO") ? null : BigDecimal.valueOf(21));
    }

    private UUID clientOf(UUID kase) {
        return db.one(UUID.class, "select client_id from cases where id = :c", "c", kase).orElseThrow();
    }

    private UUID budget(Firm f, String by, UUID kase, String title, String state, int daysAgo, LineInput... lines) {
        return as(f, by, () -> {
            UUID id = billing.createBudget(new BillingService.BudgetInput(clientOf(kase), kase, title, "Asistencia letrada en el asunto indicado.", today.minusDays(daysAgo), today.plusDays(15), "50 % a la firma y 50 % a la finalización", "No incluye recursos ni ejecución.", null, List.of(lines), null));
            if (!state.equals("BORRADOR")) billing.sendBudget(id);
            if (state.equals("ACEPTADO") || state.equals("RECHAZADO")) billing.decideBudget(id, state.equals("ACEPTADO"), "Comunicado por teléfono", null);
            db.run("update budgets set valid_until = issue_date + 30, sent_at = case when sent_at is not null then issue_date + time '10:00' end, decided_at = case when decided_at is not null then issue_date + 1 + time '12:00' end where id = :id", "id", id);
            return id;
        });
    }

    /** paid: parte cobrada del total, de 0 a 1. Las facturas de cada despacho deben crearse de la más antigua a la más reciente. */
    private void invoice(Firm f, String by, UUID kase, int daysAgo, double paid, LineInput... lines) {
        act(f, by, () -> {
            UUID id = billing.createInvoice(new BillingService.InvoiceInput(clientOf(kase), kase, null, today.minusDays(daysAgo).plusDays(30), "TRANSFERENCIA", null, null, List.of(lines), null));
            if (daysAgo < 0) return;
            billing.issue(id, today.minusDays(daysAgo));
            if (paid > 0) {
                BigDecimal total = billing.invoice(id).total();
                BigDecimal amount = paid == 1 ? total : total.multiply(BigDecimal.valueOf(paid)).setScale(2, java.math.RoundingMode.HALF_UP);
                billing.pay(id, new BillingService.PaymentInput(amount, today.minusDays(Math.max(0, daysAgo - 12)), "TRANSFERENCIA", null, "demo-" + id));
            }
        });
    }

    private void hours(Firm f, String by, UUID kase, int daysAgo, int minutes, String type, String text) {
        act(f, by, () -> time.add(new TimeService.Input(kase, null, today.minusDays(daysAgo), minutes, type, text, null, true)));
    }

    private void expense(Firm f, String by, UUID kase, int daysAgo, String kind, String treatment, String text, double amount) {
        act(f, by, () -> db.run("insert into expenses (case_id, kind, treatment, description, incurred_on, amount, vat_rate, billable) values (:c, :k, :t, :d, :o, :a, :v, true)", "c", kase, "k", kind, "t", treatment, "d", text, "o", today.minusDays(daysAgo), "a", BigDecimal.valueOf(amount), "v", BigDecimal.valueOf(treatment.equals("SUPLIDO") ? 0 : 21)));
    }

    private void lead(Firm f, String by, String name, String area, String matter, String status, int value, Integer follow, String source) {
        act(f, by, () -> db.run("insert into leads (name, phone, source, area, matter, status, estimated_value, follow_up_on, next_action, responsible_id) values (:n, :p, :s, :a, :m, :st, :v, :f, :na, :r)", "n", name, "p", phone(), "s", source, "a", area, "m", matter, "st", status, "v", value == 0 ? null : BigDecimal.valueOf(value), "f", follow == null ? null : today.plusDays(follow), "na", follow == null ? null : "Llamar para concretar", "r", f.users.get(by).userId()));
    }

    private void thread(Firm f, String by, UUID kase, String channel, String subject, String incoming, String draft) {
        act(f, by, () -> {
            UUID t = db.insert("insert into communication_threads (channel, subject, client_id, case_id, awaiting_reply) values (:ch, :s, :c, :k, :w)", "ch", channel, "s", subject, "c", clientOf(kase), "k", kase, "w", incoming != null);
            if (incoming != null) db.run("insert into messages (thread_id, direction, body, status, sent_at, created_at) values (:t, 'ENTRANTE', :b, 'RECIBIDO', :at, :at)", "t", t, "b", incoming, "at", at(-1, 17, 20));
            if (draft != null) db.run("insert into messages (thread_id, direction, author_id, body, status) values (:t, 'SALIENTE', :me, :b, 'BORRADOR')", "t", t, "me", Auth.user().userId(), "b", draft);
        });
    }

    private static byte[] scan(byte[] pdf) throws IOException {
        try (var d = Loader.loadPDF(pdf); var out = new ByteArrayOutputStream()) {
            BufferedImage img = new PDFRenderer(d).renderImageWithDPI(0, 150, org.apache.pdfbox.rendering.ImageType.GRAY);
            ImageIO.write(img, "png", out);
            return out.toByteArray();
        }
    }

    // ---------- Despachos ----------
    private void almenara(String hash) throws IOException {
        Firm f = firm("Almenara Abogados", "Madrid", "MD", "Paseo Imaginario, 12", "00000", "910 000 000", "almenara.example");
        user(f, "marta", "Marta Soler Ibáñez", "marta@almenara.example", "ADMIN", "Socia directora", 150, "#24507a", null, hash);
        user(f, "diego", "Diego Rey Montes", "diego@almenara.example", "ABOGADO", "Abogado", 120, "#2f7d6d", null, hash);
        user(f, "lucia", "Lucía Pons Aguirre", "lucia@almenara.example", "ABOGADO", "Abogada laboralista", 120, "#8a5a9e", null, hash);
        user(f, "raul", "Raúl Vidal Cano", "raul@almenara.example", "ADMINISTRACION", "Administración", 0, "#b0762b", null, hash);
        user(f, "nora", "Nora Gil Prats", "nora@almenara.example", "COLABORADOR", "Abogada en prácticas", 60, "#9b3d4a", null, hash);

        company(f, "diego", "Construcciones Valdemar, S.L.", "Madrid", "Recomendación", 620);
        person(f, "diego", "Elena", "Quiroga Sanz", "Madrid", "Web", 410);
        person(f, "lucia", "Tomás", "Herrera Bueno", "Getafe", "Recomendación", 300);
        company(f, "marta", "Hostelería Mirador, S.L.", "Madrid", "Colaborador", 540);
        person(f, "marta", "Beatriz", "Luna Carmona", "Alcobendas", "Web", 260);
        person(f, "diego", "Samir", "Haddad Nasser", "Leganés", "Asociación", 190);
        person(f, "lucia", "Paula", "Ríos Santamaría", "Madrid", "Web", 150);
        company(f, "marta", "Logística Arganda, S.L.", "Arganda del Rey", "Recomendación", 480);
        person(f, "diego", "Andrés", "Molina Vega", "Madrid", "Web", 95);
        person(f, "lucia", "Carmen", "Ortuño Leal", "Móstoles", "Recomendación", 80);
        person(f, "marta", "Jorge", "Saavedra Mira", "Madrid", "Antiguo cliente", 700);
        company(f, "diego", "Talleres Robledo, S.L.", "Coslada", "Web", 60);

        UUID main = kase(f, "diego", 0, "Civil", "Reclamación de cantidad por obra impagada", "En tramitación", 140, "Juicio ordinario", "Juzgado de Primera Instancia n.º 7 de Madrid", "512/2026", "FIJO", 3800, true, "Promociones Brezo, S.L.", "nora");
        UUID rent = kase(f, "diego", 1, "Civil", "Desahucio por falta de pago", "Presentado", 75, "Juicio verbal", "Juzgado de Primera Instancia n.º 31 de Madrid", "1204/2026", "FIJO", 1200, true, "Iván Castaño Peral");
        UUID dismissal = kase(f, "lucia", 2, "Laboral", "Impugnación de despido disciplinario", "Pendiente de resolución", 110, "Despido", "Juzgado de lo Social n.º 12 de Madrid", "655/2026", "CUOTA", 0, true, "Envasados Tajuña, S.A.", "nora");
        UUID lease = kase(f, "marta", 3, "Mercantil", "Renegociación del arrendamiento de local", "Abierto", 45, null, null, null, "HORAS", 0, false, null, "diego");
        UUID divorce = kase(f, "marta", 4, "Familia", "Divorcio contencioso y medidas", "En tramitación", 160, "Divorcio contencioso", "Juzgado de Primera Instancia n.º 24 de Madrid", "318/2026", "FIJO", 2600, true, "Óscar Prieto Lamas", "lucia");
        UUID residence = kase(f, "diego", 5, "Extranjería", "Renovación de residencia y trabajo", "En preparación", 40, null, null, null, "FIJO", 450, true, null);
        UUID wages = kase(f, "lucia", 6, "Laboral", "Reclamación de horas extraordinarias", "En preparación", 60, "Ordinario laboral", null, null, "CUOTA", 0, true, "Clínica Aurora Sur, S.L.");
        UUID advice = kase(f, "marta", 7, "Mercantil", "Asesoramiento societario recurrente", "Abierto", 420, null, null, null, "IGUALA", 350, false, null, "diego", "lucia");
        UUID traffic = kase(f, "diego", 8, "Civil", "Indemnización por accidente de tráfico", "En preparación", 50, null, null, null, "CUOTA", 0, true, "Seguros Cumbre, S.A.", "nora");
        UUID leave = kase(f, "lucia", 9, "Laboral", "Adaptación de jornada por cuidado de menor", "Abierto", 25, "Conciliación de la vida familiar", null, null, "FIJO", 700, false, "Moda Ribera, S.A.");
        UUID heir = kase(f, "marta", 10, "Civil", "Partición de herencia", "En tramitación", 330, "División de herencia", "Juzgado de Primera Instancia n.º 40 de Madrid", "77/2026", "HORAS", 0, false, "Rosario Saavedra Mira", "diego");
        UUID supplier = kase(f, "diego", 0, "Mercantil", "Resolución de contrato con proveedor de acero", "Abierto", 35, null, null, null, "HORAS", 0, true, "Aceros del Jarama, S.A.");
        kase(f, "marta", 0, "Fiscal", "Recurso contra liquidación del impuesto sobre construcciones", "Presentado", 90, "Reposición municipal", null, null, "FIJO", 900, false, null);
        UUID monitorio = kase(f, "diego", 11, "Reclamaciones", "Monitorio contra flota de reparto", "Presentado", 30, "Monitorio", "Juzgado de Primera Instancia n.º 15 de Madrid", "2210/2026", "FIJO", 400, true, "Repartos Exprés Vallecas, S.L.");
        kase(f, "marta", 3, "Administrativo", "Alegaciones a sanción de terraza", "En preparación", 20, "Procedimiento sancionador", null, null, "FIJO", 500, false, null);
        kase(f, "marta", 7, "Protección de datos", "Adecuación del registro de actividades", "Consulta inicial", 12, null, null, null, "FIJO", 1500, false, null);
        kase(f, "diego", 1, "Civil", "Reclamación a la comunidad por humedades", "Cerrado", 380, "Juicio verbal", "Juzgado de Primera Instancia n.º 3 de Madrid", "90/2025", "FIJO", 950, false, "Comunidad de propietarios Olmo 14");
        UUID crash = kase(f, "marta", 10, "Penal", "Delito contra la seguridad vial", "Archivado", 500, "Diligencias urgentes", "Juzgado de Instrucción n.º 9 de Madrid", "45/2025", "FIJO", 800, false, null);
        kase(f, "lucia", 7, "Laboral", "Modificación sustancial de condiciones", "Abierto", 28, null, null, null, "HORAS", 0, false, null, "marta");

        UUID decree = doc(f, "diego", main, "Decreto de admisión y emplazamiento", "NOTIFICACION", "INTERNO", null,
                "JUZGADO DE PRIMERA INSTANCIA N.º 7 DE MADRID", "NIG: 28079 00 2 2026 0012345", "Procedimiento ordinario 512/2026", "Demandante: Construcciones Valdemar, S.L.", "Demandado: Promociones Brezo, S.L.",
                "DECRETO", "En Madrid, a " + es.folio.common.Dates.es(today.minusDays(18)) + ".", "Se admite a trámite la demanda presentada en reclamación de 48.350,00 euros.", "Se emplaza a la parte demandada para que conteste a la demanda en el plazo de veinte días hábiles.", "Contra esta resolución cabe recurso de reposición en el plazo de cinco días.");
        doc(f, "diego", main, "Contrato de ejecución de obra", "CONTRATO", "COMPARTIDO", null, "CONTRATO DE EJECUCIÓN DE OBRA", "De una parte, Construcciones Valdemar, S.L., contratista. De otra, Promociones Brezo, S.L., promotora.", "CLÁUSULAS",
                "Primera. El contratista ejecutará la reforma de tres viviendas por un precio cerrado de 96.700,00 euros.", "Segunda. El pago se hará por certificaciones mensuales, con vencimiento a treinta días.", "Tercera. El retraso superior a sesenta días en el pago de una certificación devengará el interés legal incrementado en dos puntos.", "Cuarta. La recepción de la obra se documentará en acta firmada por ambas partes.");
        doc(f, "diego", main, "Certificaciones de obra 4 y 5", "FACTURA", "COMPARTIDO", null, "Certificación número 4: 22.150,00 euros, vencida e impagada.", "Certificación número 5: 26.200,00 euros, vencida e impagada.", "Total pendiente: 48.350,00 euros.");
        doc(f, "diego", main, "Notas sobre estrategia de prueba", "OTRO", "RESTRINGIDO", List.of(f.users.get("diego").userId(), f.users.get("marta").userId()), "Uso interno del equipo.", "La recepción de la obra se discutirá: conviene citar al jefe de obra y aportar los correos de conformidad.", "Valorar un acuerdo por encima de 40.000,00 euros si se paga en un solo plazo.");
        doc(f, "diego", main, "Demanda de juicio ordinario", "DEMANDA", "INTERNO", null, "AL JUZGADO DE PRIMERA INSTANCIA DE MADRID", "Formulo demanda de juicio ordinario en reclamación de 48.350,00 euros más intereses contra Promociones Brezo, S.L.", "HECHOS", "Primero. Las partes firmaron un contrato de ejecución de obra.", "Segundo. Las certificaciones 4 y 5 resultaron impagadas pese a los requerimientos.", "SUPLICO que se condene a la demandada al pago de la cantidad reclamada, con intereses y costas.");
        UUID fired = doc(f, "lucia", dismissal, "Carta de despido", "PRUEBA", "COMPARTIDO", null, "Envasados Tajuña, S.A.", "Le comunicamos su despido disciplinario con efectos del día de hoy por disminución continuada del rendimiento.", "La empresa pone a su disposición la liquidación de haberes por importe de 1.842,30 euros.");
        doc(f, "lucia", dismissal, "Nóminas del último semestre", "DOC_CLIENTE", "COMPARTIDO", null, "Salario bruto mensual con prorrata: 2.180,00 euros.", "Antigüedad: 3 de febrero de 2017.");
        doc(f, "lucia", dismissal, "Papeleta de conciliación", "ESCRITO", "INTERNO", null, "Papeleta de conciliación previa por despido.", "Se solicita la declaración de improcedencia y, en su caso, la readmisión.");
        doc(f, "diego", rent, "Contrato de arrendamiento de vivienda", "CONTRATO", "COMPARTIDO", null, "CONTRATO DE ARRENDAMIENTO DE VIVIENDA", "Renta mensual de 875,00 euros, pagadera del 1 al 7 de cada mes.", "Fianza: una mensualidad.");
        doc(f, "diego", rent, "Requerimiento de pago enviado", "ESCRITO", "INTERNO", null, "REQUERIMIENTO de pago de las rentas de septiembre, octubre y noviembre por importe de 2.625,00 euros.");
        doc(f, "marta", divorce, "Propuesta de convenio regulador", "ESCRITO", "COMPARTIDO", null, "Guarda y custodia compartida por semanas alternas.", "Pensión de alimentos: 280,00 euros mensuales por hijo.", "Uso de la vivienda familiar hasta la liquidación del régimen económico.");
        doc(f, "marta", divorce, "Informe de situación patrimonial", "PRUEBA", "RESTRINGIDO", List.of(f.users.get("marta").userId()), "Relación de cuentas, vehículo y vivienda.", "Pendiente de valorar las participaciones sociales.");
        doc(f, "marta", heir, "Testamento abierto", "PRUEBA", "INTERNO", null, "Testamento otorgado ante notario, con institución de herederos a partes iguales.");
        doc(f, "marta", lease, "Contrato de local y anexos", "CONTRATO", "INTERNO", null, "CONTRATO DE ARRENDAMIENTO DE LOCAL DE NEGOCIO", "Renta mensual de 3.400,00 euros, con actualización anual.", "Duración de diez años y penalización de tres mensualidades por desistimiento.");
        doc(f, "diego", traffic, "Informe médico de urgencias", "PRUEBA", "RESTRINGIDO", List.of(f.users.get("diego").userId(), f.users.get("nora").userId()), "Esguince cervical. Tratamiento conservador y rehabilitación.", "Se recomienda revisión en quince días.");
        doc(f, "diego", residence, "Lista de documentación necesaria", "OTRO", "COMPARTIDO", null, "Pasaporte completo y en vigor.", "Contrato de trabajo e informe de vida laboral.", "Certificado de empadronamiento reciente.");
        byte[] scan = scan(Exporter.pdf(new Exporter.Doc("Diligencia de ordenación", List.of(), List.of(), List.of(), List.of("JUZGADO DE PRIMERA INSTANCIA N.º 15 DE MADRID", "Monitorio 2210/2026", "Se requiere al deudor para que pague o se oponga en el plazo de veinte días."), List.of(), List.of(), List.of())));
        act(f, "diego", () -> documents.upload(new DocumentService.Meta("Diligencia escaneada", "NOTIFICACION", List.of("escaneado"), "INTERNO", null, monitorio, null, null), "diligencia-escaneada.png", scan, "SUBIDA"));

        log(f, "diego", main, "REUNION", "Primera reunión con el cliente", "Aporta contrato y certificaciones. Se le informa de costes y riesgos.", 138, false);
        log(f, "diego", main, "PRESENTACION", "Demanda presentada", "Presentada con las certificaciones 4 y 5 como documentos principales.", 96, true);
        log(f, "diego", main, "NOTIFICACION", "Demanda admitida a trámite", "El juzgado admite la demanda y emplaza a la demandada.", 18, true);
        log(f, "diego", main, "LLAMADA", "Llamada del letrado contrario", "Tantea un pago aplazado. Se le pide propuesta por escrito.", 4, false);
        log(f, "lucia", dismissal, "PRESENTACION", "Conciliación sin acuerdo", "La empresa no ofrece cantidad alguna.", 92, true);
        log(f, "lucia", dismissal, "GESTION", "Juicio celebrado", "Queda visto para sentencia.", 9, true);
        log(f, "diego", rent, "ESCRITO", "Demanda de desahucio presentada", null, 40, true);
        log(f, "marta", divorce, "REUNION", "Reunión para preparar medidas", "Se revisa el calendario escolar y los gastos de los menores.", 21, false);
        log(f, "marta", divorce, "CORREO", "Propuesta enviada a la otra parte", null, 13, true);
        log(f, "marta", lease, "LLAMADA", "Contacto con la propiedad", "Dispuestos a revisar la renta si se amplía la duración.", 6, false);
        log(f, "diego", residence, "CONSULTA", "Revisión de la documentación", "Falta el certificado de empadronamiento.", 8, false);

        deadline(f, "diego", main, "Recurso de reposición contra el decreto", "LEC_REPOSICION", 18, "CUMPLIDO", decree);
        deadline(f, "diego", main, "Contestación de la demandada", "LEC_CONTESTACION_ORDINARIO", 18, "CONFIRMADO", decree);
        deadline(f, "lucia", dismissal, "Anuncio del recurso de suplicación", "LRJS_SUPLICACION_ANUNCIO", 2, "PROPUESTO", null);
        deadline(f, "diego", monitorio, "Oposición o pago del deudor", "LEC_MONITORIO_OPOSICION", 14, "CONFIRMADO", null);
        deadline(f, "diego", rent, "Contestación al desahucio", "LEC_CONTESTACION_VERBAL", 6, "CONFIRMADO", null);
        deadline(f, "marta", divorce, "Contestación a la reconvención", "LEC_CONTESTACION_ORDINARIO", 10, "PROPUESTO", null);
        due(f, "marta", heir, "Observaciones al cuaderno particional", 1, true);
        due(f, "lucia", wages, "Presentar papeleta de conciliación", 3, true);
        due(f, "diego", supplier, "Responder al requerimiento del proveedor", 0, true);
        due(f, "marta", lease, "Vencimiento de la opción de prórroga", 24, true);
        due(f, "lucia", leave, "Respuesta de la empresa a la solicitud", 9, true);
        due(f, "diego", traffic, "Enviar reclamación previa a la aseguradora", -3, true);
        due(f, "diego", residence, "Fin de la vigencia de la tarjeta", 45, true);

        meet(f, "diego", rent, "Lanzamiento señalado", "SENALAMIENTO", 16, 10, 60, "Domicilio de la finca", true);
        meet(f, "diego", main, "Reunión para valorar la oferta", "REUNION", 1, 10, 60, "Sala 1", true);
        meet(f, "diego", supplier, "Llamada con el proveedor", "LLAMADA", 0, 12, 30, null, false);
        meet(f, "marta", divorce, "Vista de medidas provisionales", "VISTA", 8, 9, 90, "Juzgado de Primera Instancia n.º 24", true);
        meet(f, "marta", lease, "Negociación con la propiedad", "REUNION", 2, 17, 60, "Oficinas de la propiedad", false);
        meet(f, "lucia", wages, "Preparación de la conciliación", "REUNION", 1, 12, 45, "Sala 2", true);
        meet(f, "lucia", dismissal, "Llamada de seguimiento", "LLAMADA", 3, 11, 20, null, true);
        meet(f, "nora", main, "Ordenar prueba documental", "OTRO", 0, 16, 60, "Biblioteca", false);

        task(f, "diego", main, "Preparar lista de testigos", "nora", "ALTA", "EN_CURSO", 4);
        task(f, "diego", main, "Pedir informe pericial de la obra", "diego", "MEDIA", "PENDIENTE", 9);
        task(f, "diego", main, "Enviar copia del decreto al cliente", "diego", "MEDIA", "COMPLETADA", -14);
        task(f, "diego", traffic, "Calcular la indemnización según baremo", "nora", "ALTA", "PENDIENTE", 1);
        task(f, "diego", residence, "Reclamar el empadronamiento al cliente", "diego", "URGENTE", "PENDIENTE", -1);
        task(f, "diego", supplier, "Revisar cláusula de penalización", "diego", "ALTA", "EN_CURSO", 0);
        task(f, "lucia", wages, "Cuadrar el registro de jornada", "nora", "ALTA", "PENDIENTE", 2);
        task(f, "lucia", dismissal, "Preparar escenarios de sentencia", "lucia", "MEDIA", "PENDIENTE", 6);
        task(f, "lucia", leave, "Redactar propuesta de horario", "lucia", "MEDIA", "EN_REVISION", 5);
        task(f, "marta", divorce, "Solicitar certificados bancarios", "marta", "ALTA", "BLOQUEADA", 3);
        task(f, "marta", heir, "Revisar valoración de los inmuebles", "diego", "MEDIA", "PENDIENTE", 1);
        task(f, "marta", advice, "Preparar la junta anual", "lucia", "MEDIA", "PENDIENTE", 20);
        task(f, "marta", lease, "Comparar rentas de la zona", "nora", "BAJA", "PENDIENTE", null);
        task(f, "diego", rent, "Confirmar cerrajero para el lanzamiento", "nora", "MEDIA", "PENDIENTE", 12);

        budget(f, "diego", main, "Reclamación judicial de la deuda", "ACEPTADO", 139, line("HONORARIOS", "Demanda, audiencia previa y juicio", 1, 3800));
        budget(f, "diego", rent, "Procedimiento de desahucio", "ACEPTADO", 74, line("HONORARIOS", "Desahucio y reclamación de rentas", 1, 1200));
        budget(f, "marta", divorce, "Divorcio contencioso", "ACEPTADO", 158, line("HONORARIOS", "Divorcio y medidas provisionales", 1, 2600));
        budget(f, "diego", residence, "Renovación de residencia", "ENVIADO", 6, line("HONORARIOS", "Preparación y presentación de la solicitud", 1, 450), line("SUPLIDO", "Tasa administrativa", 1, 16.4));
        budget(f, "lucia", leave, "Adaptación de jornada", "ENVIADO", 12, line("HONORARIOS", "Negociación y demanda, en su caso", 1, 700));
        budget(f, "diego", supplier, "Resolución del contrato de suministro", "BORRADOR", 2, line("HONORARIOS", "Estudio y requerimiento", 6, 120));
        budget(f, "marta", heir, "Partición de herencia", "RECHAZADO", 325, line("HONORARIOS", "Cuaderno particional completo", 1, 4200));

        invoice(f, "marta", crash, 420, 1, line("HONORARIOS", "Asistencia letrada en diligencias urgentes", 1, 800));
        invoice(f, "marta", divorce, 150, 1, line("HONORARIOS", "Provisión inicial de honorarios, divorcio", 1, 1300));
        invoice(f, "diego", main, 132, 1, line("HONORARIOS", "Estudio del asunto y demanda", 1, 1900), line("GASTO", "Desplazamiento a la obra", 1, 32));
        invoice(f, "marta", advice, 92, 1, line("HONORARIOS", "Iguala mensual de asesoramiento", 1, 350));
        invoice(f, "diego", rent, 70, .5, line("HONORARIOS", "Procedimiento de desahucio, primer pago", 1, 600), line("SUPLIDO", "Derechos del procurador", 1, 95.5));
        invoice(f, "marta", advice, 61, 0, line("HONORARIOS", "Iguala mensual de asesoramiento", 1, 350));
        invoice(f, "marta", heir, 48, 0, line("HONORARIOS", "Análisis del caudal hereditario", 9, 150));
        invoice(f, "marta", advice, 31, 1, line("HONORARIOS", "Iguala mensual de asesoramiento", 1, 350));
        invoice(f, "diego", monitorio, 20, 0, line("HONORARIOS", "Petición inicial de monitorio", 1, 400));
        invoice(f, "marta", advice, 1, 0, line("HONORARIOS", "Iguala mensual de asesoramiento", 1, 350));
        invoice(f, "diego", main, -1, 0, line("HONORARIOS", "Audiencia previa", 1, 950));

        hours(f, "marta", lease, 6, 45, "Llamada", "Contacto con la propiedad");
        hours(f, "marta", lease, 5, 120, "Estudio", "Análisis del contrato y anexos");
        hours(f, "diego", supplier, 4, 90, "Estudio", "Revisión del contrato de suministro");
        hours(f, "diego", supplier, 1, 60, "Redacción", "Borrador de requerimiento");
        hours(f, "marta", heir, 14, 150, "Reunión", "Reunión con los herederos");
        hours(f, "nora", main, 3, 180, "Estudio", "Clasificación de la prueba documental");
        hours(f, "diego", main, 4, 30, "Llamada", "Conversación con el letrado contrario");
        hours(f, "lucia", wages, 7, 75, "Estudio", "Cálculo de horas extraordinarias");
        hours(f, "lucia", dismissal, 9, 210, "Vista", "Asistencia a juicio");
        expense(f, "diego", rent, 38, "PROCURADOR", "SUPLIDO", "Provisión del procurador", 120);
        expense(f, "diego", supplier, 1, "OTRO", "GASTO", "Burofax con certificación de texto", 38.6);
        expense(f, "lucia", dismissal, 9, "DESPLAZAMIENTO", "GASTO", "Taxi al juzgado", 14.2);
        act(f, "diego", () -> {
            UUID r = db.insert("insert into retainers (client_id, case_id, concept, requested_amount, requested_on) values (:c, :k, 'Provisión para procurador y perito', 900, :d)", "c", clientOf(main), "k", main, "d", today.minusDays(130));
            db.run("insert into retainer_movements (retainer_id, kind, amount, moved_on, note, idempotency_key) values (:r, 'COBRO', 900, :d, 'Transferencia', 'demo-1'), (:r, 'APLICACION_SUPLIDO', 210, :e, 'Derechos del procurador', 'demo-2')", "r", r, "d", today.minusDays(128), "e", today.minusDays(90));
        });
        act(f, "marta", () -> db.run("insert into recurring_fees (client_id, case_id, name, amount, period, next_invoice_on, vat_rate) values (:c, :k, 'Iguala mensual de asesoramiento', 350, 'MENSUAL', :n, 21)", "c", clientOf(advice), "k", advice, "n", today.withDayOfMonth(1).plusMonths(1)));

        lead(f, "marta", "Virginia Salcedo Pardo", "Familia", "Modificación de medidas", "PRIMERA_CONSULTA", 1200, 1, "Web");
        lead(f, "diego", "Panadería Trigal, S.L.", "Reclamaciones", "Facturas impagadas por un distribuidor", "PRESUPUESTO_ENVIADO", 900, -1, "Recomendación");
        lead(f, "lucia", "Rubén Cortés Lago", "Laboral", "Posible despido", "NUEVO", 0, 0, "Web");
        lead(f, "marta", "Gestoría Atocha", "Mercantil", "Pacto de socios", "REUNION_PROGRAMADA", 2500, 5, "Colaborador");
        lead(f, "diego", "Inés Barrios Toledo", "Civil", "Vicios ocultos en vivienda", "NO_INTERESADO", 1500, null, "Web");

        thread(f, "diego", main, "PORTAL", "Dudas sobre la oferta", "Buenos días. ¿Conviene aceptar un pago aplazado o seguimos con el juicio?", null);
        thread(f, "lucia", dismissal, "EMAIL", "Resultado del juicio", null, "Estimado Tomás:\n\nEl juicio ha quedado visto para sentencia. En cuanto la notifiquen le explicaremos su contenido y los pasos siguientes.\n\nUn saludo,\nLucía Pons");
        thread(f, "diego", rent, "EMAIL", "Fecha del lanzamiento", "¿Tengo que estar presente ese día?", null);

        // Notificación por revisar: se lee, propone expediente y plazo, y no crea nada hasta que alguien la confirme.
        act(f, "diego", () -> notices.importOne("diligencia-1204-2026.pdf", Exporter.pdf(new Exporter.Doc("Diligencia de ordenación", List.of(), List.of(), List.of(), List.of("JUZGADO DE PRIMERA INSTANCIA N.º 31 DE MADRID", "Juicio verbal 1204/2026", "DILIGENCIA DE ORDENACIÓN",
                "En Madrid, a " + es.folio.common.Dates.es(today.minusDays(1)) + ".", "Se da traslado a la parte actora del escrito presentado de contrario, para que en el plazo de cinco días alegue lo que a su derecho convenga."), List.of(), List.of(), List.of("Documento ficticio creado para la demostración."))), today));

        // La parte contraria de un asunto coincide con un cliente: queda pendiente de decisión.
        act(f, "diego", () -> conflicts.run("CLIENTE", "Alta de Rosario Saavedra Mira", List.of(new ConflictService.Term(ConflictService.CLIENTE, "Rosario Saavedra Mira", null)), null));

        CurrentUser p1 = user(f, "cliente1", "Gerencia de Valdemar", "cliente@valdemar.example", "CLIENTE", null, 0, "#5b6b7f", f.clients.get(0), hash);
        user(f, "cliente2", "Tomás Herrera Bueno", "tomas@correo.example", "CLIENTE", null, 0, "#5b6b7f", f.clients.get(2), hash);
        act(f, "diego", () -> db.run("insert into notifications (user_id, type, title, link, dedupe_key) values (:u, 'NOVEDAD', 'Demanda admitida a trámite', :l, 'demo-portal')", "u", p1.userId(), "l", "/portal/expedientes/" + main));
    }

    private void levante(String hash) {
        Firm f = firm("Levante Jurídico", "Valencia", "VC", "Avenida Supuesta, 8", "00000", "960 000 000", "levante.example");
        user(f, "ines", "Inés Ferrer Blasco", "ines@levante.example", "ADMIN", "Socia", 130, "#2c8aa6", null, hash);
        user(f, "pablo", "Pablo Costa Miró", "pablo@levante.example", "ABOGADO", "Abogado", 110, "#6d7a2f", null, hash);
        // Marta colabora con los dos despachos: permite probar el selector.
        user(f, "marta", "Marta Soler Ibáñez", "marta@almenara.example", "ABOGADO", "Colaboradora externa", 140, "#24507a", null, hash);
        company(f, "ines", "Cerámicas Albufera, S.L.", "Valencia", "Web", 200);
        person(f, "pablo", "Amparo", "Gisbert Moll", "Sagunto", "Recomendación", 120);
        person(f, "pablo", "Vicent", "Roca Llorens", "Valencia", "Web", 90);
        person(f, "ines", "Noelia", "Torres Aznar", "Torrent", "Web", 60);
        company(f, "ines", "Náutica Malvarrosa, S.L.", "Valencia", "Recomendación", 30);
        UUID a = kase(f, "ines", 0, "Mercantil", "Marca nacional y oposición", "En tramitación", 180, null, null, null, "FIJO", 1100, false, "Azulejos Palancia, S.A.");
        UUID b = kase(f, "pablo", 1, "Familia", "Pensión de alimentos impagada", "Presentado", 100, "Ejecución de título judicial", "Juzgado de Primera Instancia n.º 8 de Valencia", "233/2026", "FIJO", 600, true, "Marc Ferri Soto");
        UUID c = kase(f, "pablo", 2, "Civil", "Accidente en vía pública", "En preparación", 70, null, null, null, "CUOTA", 0, true, null);
        kase(f, "ines", 3, "Laboral", "Reconocimiento de relación laboral", "Abierto", 50, "Ordinario laboral", null, null, "CUOTA", 0, false, "Eventos Turia, S.L.");
        kase(f, "ines", 4, "Fiscal", "Aplazamiento de deuda tributaria", "Abierto", 25, null, null, null, "HORAS", 0, false, null);
        kase(f, "ines", 0, "Civil", "Impago de distribuidor", "Resuelto", 170, "Monitorio", "Juzgado de Primera Instancia n.º 2 de Valencia", "801/2026", "FIJO", 350, false, "Reformas Júcar, S.L.");
        kase(f, "marta", 4, "Administrativo", "Licencia de actividad náutica", "En preparación", 18, null, null, null, "FIJO", 1250, false, null, "ines");
        doc(f, "ines", a, "Resolución de suspenso", "NOTIFICACION", "INTERNO", null, "Se concede el plazo de un mes para formular alegaciones.");
        doc(f, "pablo", b, "Sentencia de divorcio", "SENTENCIA", "COMPARTIDO", null, "SENTENCIA N.º 41/2024", "FALLO: se fija una pensión de alimentos de 320,00 euros mensuales.");
        doc(f, "pablo", c, "Fotografías y parte de asistencia", "PRUEBA", "INTERNO", null, "Caída por baldosa suelta. Se aporta parte de asistencia.");
        deadline(f, "pablo", b, "Oposición a la ejecución", "PROCESAL_DIAS", 7, "CONFIRMADO", null);
        due(f, "ines", a, "Alegaciones al suspenso", 11, true);
        due(f, "pablo", c, "Presentar reclamación patrimonial", 40, true);
        due(f, "pablo", b, "Aportar extractos bancarios", 2, false);
        task(f, "pablo", c, "Pedir informe de lesiones", "pablo", "ALTA", "PENDIENTE", 3);
        task(f, "ines", a, "Buscar antecedentes registrales", "pablo", "MEDIA", "EN_CURSO", 4);
        budget(f, "pablo", b, "Ejecución de alimentos", "ACEPTADO", 99, line("HONORARIOS", "Demanda ejecutiva y seguimiento", 1, 600));
        budget(f, "ines", a, "Registro y defensa de marca", "ACEPTADO", 178, line("HONORARIOS", "Registro y oposición", 1, 1100));
        invoice(f, "ines", a, 170, 1, line("HONORARIOS", "Registro de marca", 1, 1100));
        invoice(f, "pablo", b, 60, .4, line("HONORARIOS", "Demanda ejecutiva", 1, 600));
    }

    private void norte(String hash) {
        Firm f = firm("Norte Legal", "Bilbao", "PV", "Gran Vía Ficticia, 3", "00000", "940 000 000", "nortelegal.example");
        user(f, "ane", "Ane Etxebarria Solano", "ane@nortelegal.example", "ADMIN", "Abogada", 125, "#a8573b", null, hash);
        company(f, "ane", "Forja Nervión, S.L.", "Bilbao", "Recomendación", 220);
        person(f, "ane", "Mikel", "Zabala Ugarte", "Getxo", "Web", 130);
        person(f, "ane", "Leire", "Arrieta Campos", "Barakaldo", "Web", 45);
        UUID a = kase(f, "ane", 0, "Laboral", "Expediente de regulación temporal", "En tramitación", 100, null, null, null, "HORAS", 0, false, null);
        UUID b = kase(f, "ane", 1, "Civil", "Nulidad de cláusula suelo", "Presentado", 120, "Juicio ordinario", "Juzgado de Primera Instancia n.º 11 de Bilbao", "410/2026", "CUOTA", 0, true, "Caja Cantábrica Ficticia, S.A.");
        kase(f, "ane", 2, "Extranjería", "Reagrupación familiar", "En preparación", 40, null, null, null, "FIJO", 550, true, null);
        kase(f, "ane", 1, "Civil", "Reclamación por retraso de vuelo", "Cerrado", 115, null, null, null, "FIJO", 150, false, "Aerolínea Celta Ficticia, S.A.");
        doc(f, "ane", b, "Escritura de préstamo hipotecario", "CONTRATO", "INTERNO", null, "Tipo de interés variable con un mínimo del 3,25 %.");
        deadline(f, "ane", b, "Recurso de apelación", "LEC_APELACION", 9, "PROPUESTO", null);
        due(f, "ane", a, "Fin del periodo de consultas", 7, true);
        due(f, "ane", a, "Comunicación a la autoridad laboral", 13, true);
        task(f, "ane", a, "Preparar acta de la reunión", "ane", "ALTA", "PENDIENTE", 1);
        budget(f, "ane", a, "Asesoramiento laboral", "ENVIADO", 20, line("HONORARIOS", "Negociación del periodo de consultas", 12, 125));
        invoice(f, "ane", a, 50, 0, line("HONORARIOS", "Preparación de la documentación", 8, 125));
    }
}
