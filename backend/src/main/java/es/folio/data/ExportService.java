package es.folio.data;

import es.folio.audit.Audit;
import es.folio.common.ApiException;
import es.folio.common.Db;
import es.folio.documents.DocumentService;
import es.folio.documents.FileTypes;
import es.folio.security.Access;
import es.folio.security.Auth;
import java.io.IOException;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** Salida de datos en formatos abiertos: CSV por entidad y ZIP completo con documentos y relaciones. */
@Service
@RequiredArgsConstructor
public class ExportService {
    private final Db db;
    private final DocumentService documents;
    private final Audit audit;

    /** {client} se sustituye por la condición de cliente en la exportación individual. */
    private record Source(String file, String permission, String sql) {}

    private static final Map<String, Source> SOURCES = new LinkedHashMap<>();

    private static void source(String key, String file, String permission, String sql) {
        SOURCES.put(key, new Source(file, permission, sql));
    }

    static {
        source("clientes", "clientes", "clients.read_all", "select c.id, c.kind tipo, c.display_name nombre, c.tax_id nif, c.email correo, c.phone telefono, c.address direccion, c.postal_code cp, c.city ciudad, c.province provincia, c.status estado, c.since alta, c.source origen, c.notes notas from clients c where c.deleted_at is null and {client:c.id} order by c.display_name");
        source("contactos", "contactos", "clients.read_all", "select x.id, x.client_id cliente_id, x.kind tipo, x.name nombre, x.tax_id nif, x.email correo, x.phone telefono, x.company empresa, x.position cargo, x.notes notas from contacts x where x.deleted_at is null and {client:x.client_id} order by x.name");
        source("expedientes", "expedientes", "cases.read_all", "select k.id, k.reference referencia, k.title asunto, k.client_id cliente_id, c.display_name cliente, a.name area, s.name estado, k.procedure_type procedimiento, k.court organo, k.court_number autos, k.nig, k.opened_on apertura, k.closed_on cierre, u.full_name responsable, k.description descripcion from cases k join clients c on c.id = k.client_id join practice_areas a on a.id = k.area_id join case_statuses s on s.id = k.status_id join users u on u.id = k.responsible_id where k.deleted_at is null and {client:k.client_id} order by k.reference");
        source("partes", "partes", "cases.content", "select p.id, p.case_id expediente_id, k.reference expediente, p.kind posicion, p.name nombre, p.tax_id nif, p.email correo, p.phone telefono, p.represents representa from case_parties p join cases k on k.id = p.case_id where k.deleted_at is null and {client:k.client_id} order by k.reference");
        source("bitacora", "bitacora", "cases.content", "select x.id, x.case_id expediente_id, k.reference expediente, x.occurred_at fecha, x.type tipo, x.title titulo, x.description descripcion, x.visibility visibilidad, u.full_name autor from case_activities x join cases k on k.id = x.case_id left join users u on u.id = x.user_id where x.deleted_at is null and k.deleted_at is null and {client:k.client_id} order by k.reference, x.occurred_at");
        source("plazos", "plazos", "deadlines.read", "select d.id, d.case_id expediente_id, k.reference expediente, d.title plazo, d.notified_on notificado, d.due_on vence, d.status estado, u.full_name responsable from deadlines d join cases k on k.id = d.case_id join users u on u.id = d.responsible_id where d.deleted_at is null and k.deleted_at is null and {client:k.client_id} order by d.due_on");
        source("tareas", "tareas", "cases.read_all", "select t.id, t.case_id expediente_id, k.reference expediente, t.title tarea, t.description descripcion, t.priority prioridad, t.status estado, t.due_on vence, u.full_name asignada_a from tasks t left join cases k on k.id = t.case_id left join users u on u.id = t.assignee_id where t.deleted_at is null and {client:coalesce(k.client_id, t.client_id)} order by t.created_at");
        source("citas", "citas", "cases.read_all", "select a.id, a.case_id expediente_id, a.title titulo, a.type tipo, a.starts_at inicio, a.ends_at fin, a.location lugar, a.status estado from appointments a left join cases k on k.id = a.case_id where a.deleted_at is null and {client:coalesce(k.client_id, a.client_id)} order by a.starts_at");
        source("presupuestos", "presupuestos", "billing.read", "select b.id, b.client_id cliente_id, b.case_id expediente_id, b.number numero, b.title titulo, b.issue_date fecha, b.status estado, b.subtotal base, b.vat_amount iva, b.irpf_amount irpf, b.total from budgets b where b.deleted_at is null and {client:b.client_id} order by b.issue_date");
        source("facturas", "facturas", "billing.read", "select i.id, i.client_id cliente_id, i.case_id expediente_id, i.full_number numero, i.type tipo, i.customer_name cliente, i.customer_tax_id nif, i.issue_date fecha, i.due_date vencimiento, i.status estado, i.subtotal base, i.vat_amount iva, i.irpf_amount irpf, i.disbursements suplidos, i.total, i.paid_amount cobrado from invoices i where i.deleted_at is null and {client:i.client_id} order by i.issue_date, i.number");
        source("lineas", "facturas_lineas", "billing.read", "select l.invoice_id factura_id, l.position orden, l.kind tipo, l.description concepto, l.quantity cantidad, l.unit_price precio, l.discount_pct descuento, l.vat_rate tipo_iva, l.base, l.vat iva from invoice_lines l join invoices i on i.id = l.invoice_id where i.deleted_at is null and {client:i.client_id} order by l.invoice_id, l.position");
        source("cobros", "cobros", "billing.read", "select p.id, p.invoice_id factura_id, i.full_number factura, p.amount importe, p.paid_on fecha, p.method forma, p.reference referencia from payments p join invoices i on i.id = p.invoice_id where {client:i.client_id} order by p.paid_on");
        source("horas", "horas", "billing.read", "select x.id, x.case_id expediente_id, k.reference expediente, u.full_name profesional, x.worked_on fecha, x.minutes minutos, x.activity_type actividad, x.description descripcion, x.rate tarifa, x.amount importe, x.billable facturable, x.invoice_id factura_id from time_entries x join cases k on k.id = x.case_id join users u on u.id = x.user_id where x.deleted_at is null and {client:k.client_id} order by x.worked_on");
        source("gastos", "gastos", "billing.read", "select e.id, e.case_id expediente_id, k.reference expediente, e.kind tipo, e.treatment tratamiento, e.description concepto, e.incurred_on fecha, e.amount importe, e.invoice_id factura_id from expenses e join cases k on k.id = e.case_id where e.deleted_at is null and {client:k.client_id} order by e.incurred_on");
        source("mensajes", "mensajes", "cases.content", "select m.id, t.id conversacion_id, t.channel canal, t.subject asunto, t.client_id cliente_id, t.case_id expediente_id, m.direction sentido, m.status estado, m.body texto, m.created_at fecha from messages m join communication_threads t on t.id = m.thread_id where {client:t.client_id} order by t.id, m.created_at");
        source("documentos", "documentos", "cases.content", "select d.id, d.client_id cliente_id, d.case_id expediente_id, k.reference expediente, d.name nombre, d.category categoria, d.visibility visibilidad, d.current_version version, d.created_at fecha, 'documentos/' || d.id archivo from documents d left join cases k on k.id = d.case_id where d.deleted_at is null and {client:coalesce(k.client_id, d.client_id)} order by d.created_at");
    }

    private static String scoped(String sql, UUID client) {
        return java.util.regex.Pattern.compile("\\{client:(.+?)}(?= order by| and |$)").matcher(sql).replaceAll(m -> java.util.regex.Matcher.quoteReplacement(client == null ? "true" : m.group(1) + " = :client"));
    }

    private String csv(Source s, UUID client) {
        List<Map<String, Object>> rows = client == null ? db.maps(scoped(s.sql, null)) : db.maps(scoped(s.sql, client), "client", client);
        if (rows.isEmpty()) return "\uFEFFSin datos\r\n";
        List<List<String>> out = new ArrayList<>();
        for (Map<String, Object> r : rows) out.add(r.values().stream().map(ExportService::text).toList());
        return Tables.write(new ArrayList<>(rows.getFirst().keySet()), out);
    }

    private static String text(Object o) {
        return switch (o) {
            case null -> "";
            case Boolean b -> b ? "Sí" : "No";
            case BigDecimal b -> b.toPlainString().replace('.', ',');
            default -> o.toString();
        };
    }

    public byte[] entity(String key) {
        Source s = SOURCES.get(key);
        if (s == null) throw ApiException.notFound("Exportación");
        Auth.require("exports.run");
        Auth.require(s.permission);
        audit.log("EXPORTAR", "DATOS", null, "Exportación de " + key + " en CSV");
        return csv(s, null).getBytes(StandardCharsets.UTF_8);
    }

    record Doc(UUID id, String name) {}

    /** Todo el despacho o un solo cliente (derecho de acceso y portabilidad). Escribe en flujo, sin cargar todo en memoria. */
    public void full(UUID client, OutputStream out) throws IOException {
        requireFull();
        if (client != null && db.count("select count(*) from clients where id = :c", "c", client) == 0) throw ApiException.notFound("Cliente");
        audit.log("EXPORTAR", client == null ? "DATOS" : "CLIENTE", client, client == null ? "Exportación completa del despacho" : "Exportación completa de los datos del cliente");
        try (ZipOutputStream zip = new ZipOutputStream(out, StandardCharsets.UTF_8)) {
            for (Source s : SOURCES.values()) {
                zip.putNextEntry(new ZipEntry(s.file + ".csv"));
                zip.write(csv(s, client).getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();
            }
            List<String> missing = new ArrayList<>();
            String sql = "select d.id, d.name from documents d left join cases k on k.id = d.case_id where d.deleted_at is null and " + Access.documentScope("d") + (client == null ? "" : " and coalesce(k.client_id, d.client_id) = :client");
            for (Doc d : client == null ? db.list(Doc.class, sql, "me", Access.me()) : db.list(Doc.class, sql, "me", Access.me(), "client", client)) {
                try {
                    DocumentService.Content c = documents.current(d.id);
                    zip.putNextEntry(new ZipEntry("documentos/" + d.id + "/" + FileTypes.safeName(c.fileName())));
                    zip.write(c.data());
                    zip.closeEntry();
                } catch (RuntimeException e) {
                    missing.add(d.id + ";" + d.name);
                }
            }
            zip.putNextEntry(new ZipEntry("LEEME.txt"));
            zip.write(("Exportación de Folio\n\nCada archivo CSV usa punto y coma y codificación UTF-8. Las columnas terminadas en Id enlazan unos archivos con otros.\nLos documentos están en documentos/<id>/.\n"
                    + (missing.isEmpty() ? "" : "\nNo se pudieron incluir estos documentos:\n" + String.join("\n", missing) + "\n")).getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
        }
    }

    void requireFull() {
        for (String p : List.of("exports.run", "clients.read_all", "cases.read_all", "cases.content", "billing.read")) Auth.require(p);
    }

    static List<String> keys() {
        return List.copyOf(SOURCES.keySet());
    }
}
