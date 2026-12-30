package es.folio.reports;

import es.folio.common.Labels;
import es.folio.billing.Money;
import es.folio.common.ApiException;
import es.folio.common.Dates;
import es.folio.common.Db;
import es.folio.data.Tables;
import es.folio.documents.Exporter;
import es.folio.documents.Templates;
import es.folio.audit.Audit;
import es.folio.security.Access;
import es.folio.security.Auth;
import es.folio.security.Can;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ContentDisposition;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Panel de inicio e informes. Todas las cifras salen de los registros y respetan el ámbito de quien consulta. */
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
class ReportController {
    private final Db db;
    private final Templates templates;
    private final Audit audit;

    /** money: columnas en euros. numeric: columnas alineadas a la derecha. */
    record Section(String key, String title, String note, List<String> headers, List<List<Object>> rows, List<Integer> money, List<Integer> numeric) {}
    record Figure(String key, String label, Object value, String unit) {}
    record Report(String kind, String title, LocalDate from, LocalDate to, List<Figure> figures, List<Section> sections) {}

    // ---------- Panel ----------
    @GetMapping("/dashboard")
    Map<String, Object> dashboard() {
        Map<String, Object> m = new LinkedHashMap<>();
        Object[] me = {"me", Access.me()};
        if (Auth.can("cases.read")) {
            String scope = Access.caseScope("k");
            m.put("openCases", db.count("select count(*) from cases k join case_statuses s on s.id = k.status_id where k.deleted_at is null and s.category = 'ABIERTO' and " + scope, me));
            m.put("recentCases", db.maps("select k.id, k.reference, k.title, c.display_name client_name, a.name area_name, a.color area_color, s.name status_name, k.updated_at from cases k join clients c on c.id = k.client_id join practice_areas a on a.id = k.area_id join case_statuses s on s.id = k.status_id where k.deleted_at is null and s.category <> 'CERRADO' and " + scope + " order by k.updated_at desc limit 6", me));
            if (Auth.can("cases.content")) m.put("activity", db.maps("select x.id, x.case_id, k.reference case_reference, x.type, x.title, x.occurred_at, u.full_name user_name, x.origin from case_activities x join cases k on k.id = x.case_id left join users u on u.id = x.user_id where x.deleted_at is null and k.deleted_at is null and " + scope + " order by x.created_at desc limit 8", me));
        }
        if (Auth.can("deadlines.read")) {
            String from = " from deadlines d join cases k on k.id = d.case_id where d.deleted_at is null and k.deleted_at is null and d.status in ('PROPUESTO','CONFIRMADO') and " + Access.caseScope("k");
            m.put("deadlines", db.maps("select d.id, d.case_id, k.reference case_reference, k.title case_title, d.title, d.due_on, d.status, (select full_name from users where id = d.responsible_id) responsible_name" + from + " order by d.due_on limit 8", me));
            m.put("overdueDeadlines", db.count("select count(*)" + from + " and d.due_on < current_date", me));
            m.put("weekDeadlines", db.count("select count(*)" + from + " and d.due_on between current_date and current_date + 7", me));
            m.put("unconfirmedDeadlines", db.count("select count(*)" + from + " and d.status = 'PROPUESTO'", me));
        }
        if (Auth.can("tasks.use")) {
            String mine = " from tasks t where t.deleted_at is null and t.status not in ('COMPLETADA','CANCELADA') and (t.assignee_id = :me or exists (select 1 from task_collaborators tc where tc.task_id = t.id and tc.user_id = :me))";
            m.put("tasks", db.maps("select t.id, t.title, t.priority, t.status, t.due_on, t.case_id, (select reference from cases where id = t.case_id) case_reference" + mine + " order by t.due_on nulls last, array_position(array['URGENTE','ALTA','MEDIA','BAJA'], t.priority) limit 8", me));
            m.put("openTasks", db.count("select count(*)" + mine, me));
        }
        if (Auth.can("calendar.use")) m.put("today", db.maps("select a.id, a.title, a.type, a.starts_at, a.ends_at, a.location, a.case_id, (select reference from cases where id = a.case_id) case_reference from appointments a where a.deleted_at is null and a.status = 'PROGRAMADA' and a.user_id = :me and a.starts_at >= date_trunc('day', now() at time zone 'Europe/Madrid') at time zone 'Europe/Madrid' and a.starts_at < (date_trunc('day', now() at time zone 'Europe/Madrid') + interval '2 days') at time zone 'Europe/Madrid' order by a.starts_at limit 8", me));
        if (Auth.can("billing.read")) {
            String scope = " and " + Access.optionalCaseScope("i", "created_by");
            m.put("receivable", db.one(BigDecimal.class, "select coalesce(sum(total - paid_amount), 0) from invoices i where type = 'F1' and status in ('EMITIDA','PARCIAL')" + scope, me).orElse(BigDecimal.ZERO));
            m.put("overdueInvoices", db.maps("select i.id, i.full_number, i.customer_name client_name, i.due_date, i.total - i.paid_amount pending from invoices i where type = 'F1' and status in ('EMITIDA','PARCIAL') and due_date < current_date" + scope + " order by i.due_date limit 5", me));
            m.put("overdueAmount", db.one(BigDecimal.class, "select coalesce(sum(total - paid_amount), 0) from invoices i where type = 'F1' and status in ('EMITIDA','PARCIAL') and due_date < current_date" + scope, me).orElse(BigDecimal.ZERO));
        }
        if (Auth.can("deadlines.write")) m.put("pendingNotices", db.count("select count(*) from court_notices n where n.status = 'PENDIENTE' and (n.created_by = :me or " + Auth.can("cases.read_all") + ")", me));
        if (Auth.can("conflicts.decide")) m.put("pendingConflicts", db.count("select count(*) from conflict_checks where status = 'PENDIENTE'"));
        if (Auth.can("leads.manage")) m.put("leadsToFollow", db.count("select count(*) from leads where deleted_at is null and status not in ('CONVERTIDO','NO_INTERESADO','CERRADO') and follow_up_on <= current_date"));
        if (Auth.can("communications.use")) m.put("awaitingReply", db.count("select count(*) from communication_threads t where t.status = 'ABIERTO' and t.awaiting_reply and " + Access.optionalCaseScope("t", "created_by"), me));
        return m;
    }

    // ---------- Informes ----------
    @GetMapping("/reports/{kind}")
    @Can("reports.read")
    Report report(@PathVariable String kind, @RequestParam LocalDate from, @RequestParam LocalDate to) {
        if (to.isBefore(from)) throw ApiException.field("to", "La fecha final no puede ser anterior a la inicial");
        if (ChronoUnit.DAYS.between(from, to) > 1830) throw ApiException.field("from", "El periodo máximo es de cinco años");
        return switch (kind) {
            case "juridica" -> legal(from, to);
            case "economica" -> {
                Auth.require("reports.economic");
                yield economic(from, to);
            }
            case "comercial" -> {
                Auth.require("leads.manage");
                yield commercial(from, to);
            }
            default -> throw ApiException.notFound("Informe");
        };
    }

    @GetMapping("/reports/{kind}/export")
    @Can("reports.read")
    ResponseEntity<byte[]> export(@PathVariable String kind, @RequestParam LocalDate from, @RequestParam LocalDate to, @RequestParam(defaultValue = "pdf") String format) {
        Report r = report(kind, from, to);
        String name = "Informe " + kind + " " + from + " a " + to;
        audit.log("EXPORTAR", "INFORME", null, r.title + " (" + format + ")");
        if ("csv".equalsIgnoreCase(format)) {
            List<List<String>> rows = new ArrayList<>();
            r.figures.forEach(f -> rows.add(List.of("Resumen", f.label, plain(f.value))));
            for (Section s : r.sections) {
                rows.add(List.of());
                rows.add(List.of(s.title));
                rows.add(s.headers);
                s.rows.forEach(x -> rows.add(x.stream().map(ReportController::plain).toList()));
            }
            return ResponseEntity.ok().header("Content-Type", "text/csv; charset=utf-8").header("Content-Disposition", ContentDisposition.attachment().filename(name + ".csv", StandardCharsets.UTF_8).build().toString())
                    .body(Tables.write(List.of(r.title, Dates.es(from), Dates.es(to)), rows).getBytes(StandardCharsets.UTF_8));
        }
        List<List<String>> facts = new ArrayList<>(List.of(List.of("Periodo", Dates.es(from) + " a " + Dates.es(to))));
        r.figures.forEach(f -> facts.add(List.of(f.label, "EUR".equals(f.unit) ? Money.eur((BigDecimal) f.value) : plain(f.value) + (f.unit == null ? "" : " " + f.unit))));
        List<Exporter.Table> tables = r.sections.stream().filter(s -> !s.rows.isEmpty()).map(s -> new Exporter.Table(first(s.title, s.headers), s.rows.stream().map(x -> {
            List<String> l = new ArrayList<>();
            for (int i = 0; i < x.size(); i++) l.add(s.money.contains(i) && x.get(i) instanceof BigDecimal b ? Money.eur(b) : plain(x.get(i)));
            return l;
        }).toList(), s.numeric)).toList();
        return Exporter.response(new Exporter.Doc(r.title, templates.lines(templates.letterhead(Auth.user().orgId())), List.of(), facts, List.of(), tables, List.of(), r.sections.stream().filter(s -> s.note != null).map(s -> s.title + ": " + s.note).toList()), "pdf", name);
    }

    private static List<String> first(String title, List<String> h) {
        List<String> l = new ArrayList<>(h);
        l.set(0, title + ": " + h.getFirst().toLowerCase());
        return l;
    }

    private static String plain(Object o) {
        return switch (o) {
            case null -> "";
            case BigDecimal b -> b.toPlainString().replace('.', ',');
            case LocalDate d -> Dates.es(d);
            case java.sql.Date d -> Dates.es(d.toLocalDate());
            default -> o.toString();
        };
    }

    private List<List<Object>> rows(String sql, Object... p) {
        return db.maps(sql, p).stream().map(m -> (List<Object>) new ArrayList<>(m.values())).toList();
    }

    private Object value(String sql, Object... p) {
        return db.maps(sql, p).getFirst().values().iterator().next();
    }

    private Report legal(LocalDate from, LocalDate to) {
        Object[] p = {"f", from, "t", to, "me", Access.me()};
        String scope = " and " + Access.caseScope("k");
        String deadlines = " from deadlines d join cases k on k.id = d.case_id where d.deleted_at is null and k.deleted_at is null and d.due_on between :f and :t and d.status <> 'CANCELADO'" + scope;
        List<Figure> f = new ArrayList<>();
        f.add(new Figure("opened", "Expedientes abiertos en el periodo", value("select count(*) from cases k where k.deleted_at is null and k.opened_on between :f and :t" + scope, p), null));
        f.add(new Figure("closed", "Expedientes cerrados en el periodo", value("select count(*) from cases k where k.deleted_at is null and k.closed_on between :f and :t" + scope, p), null));
        f.add(new Figure("active", "Expedientes en curso hoy", value("select count(*) from cases k join case_statuses s on s.id = k.status_id where k.deleted_at is null and s.category = 'ABIERTO'" + scope, "me", Access.me()), null));
        f.add(new Figure("deadlines", "Plazos con vencimiento en el periodo", value("select count(*)" + deadlines, p), null));
        f.add(new Figure("late", "Plazos cumplidos fuera de fecha o vencidos", value("select count(*)" + deadlines + " and ((d.status = 'CUMPLIDO' and (d.completed_at at time zone 'Europe/Madrid')::date > d.due_on) or (d.status in ('PROPUESTO','CONFIRMADO') and d.due_on < current_date))", p), null));
        List<Section> s = new ArrayList<>();
        s.add(new Section("area", "Por área", null, List.of("Área", "En curso", "Abiertos en el periodo", "Cerrados en el periodo"), rows("select a.name, count(*) filter (where s.category = 'ABIERTO') open, count(*) filter (where k.opened_on between :f and :t) opened, count(*) filter (where k.closed_on between :f and :t) closed from cases k join practice_areas a on a.id = k.area_id join case_statuses s on s.id = k.status_id where k.deleted_at is null" + scope + " group by a.name order by 2 desc, 1", p), List.of(), List.of(1, 2, 3)));
        s.add(new Section("status", "Por estado", "situación a día de hoy", List.of("Estado", "Expedientes"), rows("select s.name, count(*) n from cases k join case_statuses s on s.id = k.status_id where k.deleted_at is null" + scope + " group by s.name, s.position order by s.position", "me", Access.me()), List.of(), List.of(1)));
        s.add(new Section("lawyer", "Por responsable", null, List.of("Responsable", "En curso", "Plazos del periodo", "Tareas completadas", "Horas registradas"), rows("""
                select u.full_name, (select count(*) from cases k join case_statuses cs on cs.id = k.status_id where k.responsible_id = u.id and k.deleted_at is null and cs.category = 'ABIERTO' and %1$s) a,
                (select count(*) from deadlines d join cases k on k.id = d.case_id where d.responsible_id = u.id and d.deleted_at is null and d.due_on between :f and :t and %1$s) b,
                (select count(*) from tasks t join cases k on k.id = t.case_id where t.assignee_id = u.id and t.deleted_at is null and (t.completed_at at time zone 'Europe/Madrid')::date between :f and :t and %1$s) c,
                (select coalesce(round(sum(x.minutes) / 60.0, 1), 0) from time_entries x join cases k on k.id = x.case_id where x.user_id = u.id and x.deleted_at is null and x.worked_on between :f and :t and %1$s) d
                from users u join memberships m on m.user_id = u.id where m.client_id is null and m.active order by 2 desc, 1""".formatted(Access.caseScope("k")), p), List.of(), List.of(1, 2, 3, 4)));
        s.add(new Section("activity", "Actuaciones por tipo", null, List.of("Tipo", "Actuaciones"), rows("select " + Labels.sql("x.type", Labels.ACTIVITY) + ", count(*) n from case_activities x join cases k on k.id = x.case_id where x.deleted_at is null and k.deleted_at is null and (x.occurred_at at time zone 'Europe/Madrid')::date between :f and :t" + scope + " group by x.type order by 2 desc", p), List.of(), List.of(1)));
        return new Report("juridica", "Informe de actividad jurídica", from, to, f, s);
    }

    private Report economic(LocalDate from, LocalDate to) {
        Object[] p = {"f", from, "t", to};
        // Las rectificativas R1 llevan importes en negativo, así que la suma es neta.
        String issued = " from invoices i where i.status <> 'BORRADOR' and i.issue_date between :f and :t";
        List<Figure> f = new ArrayList<>();
        f.add(new Figure("net", "Base facturada", value("select coalesce(sum(subtotal), 0)" + issued, p), "EUR"));
        f.add(new Figure("total", "Total facturado", value("select coalesce(sum(total), 0)" + issued, p), "EUR"));
        f.add(new Figure("collected", "Cobrado en el periodo", value("select coalesce(sum(amount), 0) from payments where paid_on between :f and :t", p), "EUR"));
        f.add(new Figure("receivable", "Pendiente de cobro hoy", value("select coalesce(sum(total - paid_amount), 0) from invoices where status in ('EMITIDA','PARCIAL')"), "EUR"));
        f.add(new Figure("overdue", "Vencido hoy", value("select coalesce(sum(total - paid_amount), 0) from invoices where status in ('EMITIDA','PARCIAL') and due_date < current_date"), "EUR"));
        f.add(new Figure("retainers", "Provisiones sin aplicar hoy", value("select coalesce(sum(case kind when 'COBRO' then amount else -amount end), 0) from retainer_movements"), "EUR"));
        f.add(new Figure("unbilled", "Horas facturables sin facturar", value("select coalesce(sum(amount), 0) from time_entries where deleted_at is null and billable and invoice_id is null"), "EUR"));
        f.add(new Figure("expenses", "Gastos del periodo, sin suplidos", value("select coalesce(sum(amount), 0) from expenses where deleted_at is null and treatment = 'GASTO' and incurred_on between :f and :t", p), "EUR"));
        List<Section> s = new ArrayList<>();
        s.add(new Section("month", "Por mes", null, List.of("Mes", "Base facturada", "IVA", "IRPF", "Cobrado"), rows("""
                select to_char(g, 'YYYY-MM') mes, coalesce((select sum(subtotal) from invoices where status <> 'BORRADOR' and issue_date between greatest(g::date, :f) and least((g + interval '1 month - 1 day')::date, :t)), 0) a,
                coalesce((select sum(vat_amount) from invoices where status <> 'BORRADOR' and issue_date between greatest(g::date, :f) and least((g + interval '1 month - 1 day')::date, :t)), 0) b,
                coalesce((select sum(irpf_amount) from invoices where status <> 'BORRADOR' and issue_date between greatest(g::date, :f) and least((g + interval '1 month - 1 day')::date, :t)), 0) c,
                coalesce((select sum(amount) from payments where paid_on between greatest(g::date, :f) and least((g + interval '1 month - 1 day')::date, :t)), 0) d
                from generate_series(date_trunc('month', :f::date), :t::date, interval '1 month') g order by 1""", p), List.of(1, 2, 3, 4), List.of(1, 2, 3, 4)));
        s.add(new Section("area", "Por área", "base imponible de facturas ligadas a un expediente", List.of("Área", "Facturas", "Base facturada"), rows("select a.name, count(*) n, sum(i.subtotal) s from invoices i join cases k on k.id = i.case_id join practice_areas a on a.id = k.area_id where i.status <> 'BORRADOR' and i.issue_date between :f and :t group by a.name order by 3 desc", p), List.of(2), List.of(1, 2)));
        s.add(new Section("client", "Clientes con mayor facturación", "los veinte primeros", List.of("Cliente", "Facturas", "Total facturado", "Pendiente"), rows("select c.display_name, count(*) n, sum(i.total) a, sum(case when i.status in ('EMITIDA','PARCIAL') then i.total - i.paid_amount else 0 end) b from invoices i join clients c on c.id = i.client_id where i.status <> 'BORRADOR' and i.issue_date between :f and :t group by c.id, c.display_name order by 3 desc limit 20", p), List.of(2, 3), List.of(1, 2, 3)));
        s.add(new Section("lawyer", "Horas por profesional", null, List.of("Profesional", "Horas", "Facturables", "Valor", "Ya facturado"), rows("select u.full_name, round(sum(x.minutes) / 60.0, 1) a, round(coalesce(sum(x.minutes) filter (where x.billable), 0) / 60.0, 1) b, coalesce(sum(x.amount) filter (where x.billable), 0) c, coalesce(sum(x.amount) filter (where x.invoice_id is not null), 0) d from time_entries x join users u on u.id = x.user_id where x.deleted_at is null and x.worked_on between :f and :t group by u.full_name order by 2 desc", p), List.of(3, 4), List.of(1, 2, 3, 4)));
        s.add(new Section("aging", "Antigüedad de la deuda", "facturas vencidas a día de hoy", List.of("Tramo", "Facturas", "Pendiente"), rows("select tramo, count(*) n, sum(p) s from (select total - paid_amount p, case when current_date - due_date <= 30 then '1 a 30 días' when current_date - due_date <= 60 then '31 a 60 días' when current_date - due_date <= 90 then '61 a 90 días' else 'Más de 90 días' end tramo, due_date from invoices where status in ('EMITIDA','PARCIAL') and due_date < current_date) x group by tramo order by max(due_date) desc"), List.of(2), List.of(1, 2)));
        // Rentabilidad: lo facturado menos los gastos del asunto, y lo que eso supone por hora trabajada. Los suplidos no cuentan: son dinero del cliente.
        String work = """
                with b as (select case_id, sum(subtotal) v from invoices where status <> 'BORRADOR' and case_id is not null and issue_date between :f and :t group by 1),
                     g as (select case_id, sum(amount) v from expenses where deleted_at is null and treatment = 'GASTO' and incurred_on between :f and :t group by 1),
                     h as (select case_id, user_id, sum(minutes) m from time_entries where deleted_at is null and worked_on between :f and :t group by 1, 2),
                     w as (select case_id, sum(m) m from h group by 1),
                     n as (select k.id, k.reference, k.title, k.responsible_id, coalesce(b.v, 0) b, coalesce(g.v, 0) g, coalesce(w.m, 0) m from cases k left join b on b.case_id = k.id left join g on g.case_id = k.id left join w on w.case_id = k.id
                           where k.deleted_at is null and coalesce(b.v, g.v, w.m) is not null)
                """;
        String perHour = "case when sum(m) > 0 then round(sum(b - g) * 60 / sum(m), 2) end";
        s.add(new Section("profit_case", "Rentabilidad por expediente", "facturado menos gastos del asunto; no descuenta sueldos ni gastos generales. Los treinta con más resultado", List.of("Expediente", "Base facturada", "Gastos", "Resultado", "Horas", "Resultado por hora"),
                rows(work + "select reference || ', ' || title, sum(b) b, sum(g) g, sum(b - g) r, round(sum(m) / 60.0, 1) h, " + perHour + " x from n group by id, reference, title order by r desc, reference limit 30", p), List.of(3, 1, 2, 5), List.of(1, 2, 3, 4, 5)));
        s.add(new Section("profit_lawyer", "Rentabilidad por profesional", "lo de cada expediente se reparte según las horas que dedicó cada persona; sin horas, a quien lo lleva", List.of("Profesional", "Base facturada", "Gastos", "Resultado", "Horas", "Resultado por hora"),
                rows(work + """
                        , x as (select h.user_id, n.b * h.m / n.m b, n.g * h.m / n.m g, h.m from h join n on n.id = h.case_id union all select responsible_id, b, g, 0 from n where m = 0)
                        select u.full_name, round(sum(b), 2) b, round(sum(g), 2) g, round(sum(b - g), 2) r, round(sum(m) / 60.0, 1) h,\s""" + perHour + " y from x join users u on u.id = x.user_id group by u.id, u.full_name order by r desc", p), List.of(3, 1, 2, 5), List.of(1, 2, 3, 4, 5)));
        s.add(new Section("expenses", "Gastos y suplidos", "los suplidos se pagan por cuenta del cliente y no son un gasto del despacho", List.of("Concepto", "Apuntes", "Gastos", "Suplidos", "Sin justificante", "Por facturar"),
                rows("select " + es.folio.common.Labels.sql("kind", es.folio.common.Labels.EXPENSE) + " k, count(*) n, coalesce(sum(amount) filter (where treatment = 'GASTO'), 0) a, coalesce(sum(amount) filter (where treatment = 'SUPLIDO'), 0) b, count(*) filter (where document_id is null) c, coalesce(sum(amount) filter (where billable and invoice_id is null), 0) d from expenses where deleted_at is null and incurred_on between :f and :t group by 1 order by sum(amount) desc", p), List.of(2, 3, 5), List.of(1, 2, 3, 4, 5)));
        return new Report("economica", "Informe económico", from, to, f, s);
    }

    private Report commercial(LocalDate from, LocalDate to) {
        Object[] p = {"f", from, "t", to};
        String leads = " from leads l where l.deleted_at is null and (l.created_at at time zone 'Europe/Madrid')::date between :f and :t";
        long total = ((Number) value("select count(*)" + leads, p)).longValue();
        long won = ((Number) value("select count(*)" + leads + " and l.status = 'CONVERTIDO'", p)).longValue();
        List<Figure> f = new ArrayList<>();
        f.add(new Figure("leads", "Potenciales clientes recibidos", total, null));
        f.add(new Figure("won", "Convertidos en clientes", won, null));
        f.add(new Figure("rate", "Conversión", total == 0 ? null : BigDecimal.valueOf(won * 100.0 / total).setScale(1, java.math.RoundingMode.HALF_UP), "%"));
        f.add(new Figure("clients", "Clientes nuevos", value("select count(*) from clients where deleted_at is null and (created_at at time zone 'Europe/Madrid')::date between :f and :t", p), null));
        List<Section> s = new ArrayList<>();
        s.add(new Section("source", "Por origen", null, List.of("Origen", "Recibidos", "Convertidos"), rows("select coalesce(nullif(l.source, ''), 'Sin indicar') o, count(*) a, count(*) filter (where l.status = 'CONVERTIDO') b" + leads + " group by 1 order by 2 desc", p), List.of(), List.of(1, 2)));
        s.add(new Section("status", "Por situación", null, List.of("Situación", "Potenciales clientes", "Valor estimado"), rows("select " + Labels.sql("l.status", Labels.LEAD) + ", count(*) a, coalesce(sum(l.estimated_value), 0) b" + leads + " group by l.status order by 2 desc", p), List.of(2), List.of(1, 2)));
        if (Auth.can("billing.read")) s.add(new Section("budgets", "Presupuestos emitidos", null, List.of("Situación", "Presupuestos", "Importe"), rows("select " + Labels.sql("status", Labels.BUDGET) + ", count(*) a, sum(total) b from budgets where deleted_at is null and issue_date between :f and :t group by status order by 2 desc", p), List.of(2), List.of(1, 2)));
        return new Report("comercial", "Informe comercial", from, to, f, s);
    }
}
