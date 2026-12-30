package es.folio.ai;

import es.folio.agenda.AppointmentService;
import es.folio.agenda.DeadlineCalculator;
import es.folio.agenda.DeadlineService;
import es.folio.agenda.TaskService;
import es.folio.billing.BillingService;
import es.folio.billing.TimeService;
import es.folio.cases.CaseService;
import es.folio.comms.CommsService;
import es.folio.common.ApiException;
import es.folio.common.Dates;
import es.folio.common.Db;
import es.folio.common.Json;
import es.folio.crm.ClientService;
import es.folio.documents.DocumentService;
import es.folio.security.Access;
import es.folio.security.Auth;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import org.springframework.stereotype.Component;

/**
 * Herramientas de negocio compartidas por el asistente y el servidor MCP. Todas pasan por los mismos
 * servicios y permisos que la interfaz. Las de escritura solo se proponen: las ejecuta una persona al confirmar.
 */
@Component
public class ToolRegistry {
    /** Operaciones que ninguna IA puede iniciar, ni siquiera con confirmación. */
    public static final List<String> RESTRICTED = List.of("Emitir o rectificar facturas", "Registrar cobros", "Enviar mensajes o correos", "Compartir documentos con el cliente", "Confirmar plazos", "Resolver conflictos de intereses", "Eliminar datos", "Cambiar usuarios, permisos o configuración");

    public record Tool(String name, String title, String description, String permission, boolean write, Map<String, Object> schema, Function<Args, String> describe, Function<Args, Object> run) {}
    record Prop(String name, String type, String description, boolean required, List<String> options) {}
    record CaseRef(UUID id, String reference, String title) {}
    record ClientRef(UUID id, String displayName) {}

    private final Map<String, Tool> tools = new LinkedHashMap<>();
    private final Db db;
    private final Access access;

    static Prop req(String n, String type, String d) {
        return new Prop(n, type, d, true, null);
    }

    static Prop opt(String n, String type, String d) {
        return new Prop(n, type, d, false, null);
    }

    static Prop oneOf(String n, String d, boolean required, String... options) {
        return new Prop(n, "string", d, required, List.of(options));
    }

    public ToolRegistry(Db db, Access access, ClientService clients, CaseService cases, TaskService tasks, DeadlineService deadlines, AppointmentService agenda, TimeService time, BillingService billing, DocumentService documents, Retriever retriever, CommsService comms, CaseFacts facts) {
        this.db = db;
        this.access = access;
        // ---------- Lectura ----------
        read("buscar_clientes", "Buscar clientes", "Busca clientes por nombre, NIF, correo o teléfono.", "clients.read", a -> clients.list(a.str("texto"), null, null, null, null, 0, 25).items(), opt("texto", "string", "Nombre, NIF, correo o teléfono; sin él, todos"));
        read("buscar_expedientes", "Buscar expedientes", "Busca expedientes por referencia, asunto, cliente o número de autos.", "cases.read", a -> cases.list(a.str("texto"), null, null, null, a.str("situacion"), a.bool("solo_mios") ? Access.me() : null, null, 0, 25).items(),
                opt("texto", "string", "Referencia, asunto, cliente o autos"), oneOf("situacion", "Filtra por situación. ABIERTO: los que siguen pendientes", false, "PREVIO", "ABIERTO", "CERRADO"), opt("solo_mios", "boolean", "Solo los que lleva o en los que participa quien pregunta"));
        read("consultar_expediente", "Consultar expediente", "Ficha del expediente: estado, órgano, autos, partes y equipo.", "cases.read", a -> {
            CaseRef k = a.kase();
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("expediente", cases.detail(k.id));
            if (Auth.can("cases.content")) m.put("partes", cases.parties(k.id));
            m.put("equipo", cases.team(k.id).stream().map(CaseService.Member::name).toList());
            return m;
        }, req("expediente", "string", "Referencia del expediente, con el formato AAAA/NNN"));
        read("consultar_bitacora", "Consultar bitácora", "Actuaciones registradas en un expediente, de la más reciente a la más antigua.", "cases.content", a -> cases.activities(a.kase().id, null, null, 30), req("expediente", "string", "Referencia del expediente"));
        read("consultar_actividad", "Consultar actividad reciente", "Qué ha ocurrido: actuaciones de un expediente, o de todos los que la persona puede ver, entre dos fechas. De la más reciente a la más antigua.", "cases.content", a -> activity(a.has("expediente") ? a.kase().id : null, a.date("desde"), a.date("hasta")),
                opt("expediente", "string", "Referencia del expediente; sin ella, todos"), opt("desde", "string", "Fecha AAAA-MM-DD"), opt("hasta", "string", "Fecha AAAA-MM-DD"));
        read("resumir_expediente", "Resumir expediente", "Todo lo que consta en un expediente, frase a frase y con su origen: ficha, partes, plazos, actuaciones, tareas pendientes, documentos e importes. No valora.", "cases.content", a -> facts.of(a.kase().id), req("expediente", "string", "Referencia del expediente"));
        read("mensajes_sin_responder", "Mensajes sin responder", "Conversaciones en las que el cliente espera respuesta del despacho.", "communications.use", a -> comms.list(null, null, "ABIERTO", null, a.has("expediente") ? a.kase().id : null, true, null, null, null, 0, 40).items().stream()
                        .map(t -> row("cliente", t.clientName(), "asunto", t.subject(), "canal", t.channel(), "expediente", t.caseReference(), "ultimo_mensaje", t.lastMessageAt().atZone(ZoneId.systemDefault()).toLocalDate())).toList(),
                opt("expediente", "string", "Referencia del expediente"));
        read("documentacion_pendiente", "Documentación pendiente", "Lo que consta como pendiente de aportar, firmar o justificar: tareas sobre documentación, hojas de encargo sin firmar, gastos sin justificante y documentos que no se han podido leer. Folio no sabe qué documentos exige cada asunto.", "cases.content", a -> missing(a.has("expediente") ? a.kase().id : null),
                opt("expediente", "string", "Referencia del expediente; sin ella, todos"));
        read("consultar_plazos", "Consultar plazos", "Plazos procesales abiertos, con su vencimiento y si están confirmados.", "deadlines.read", a -> deadlines.list(a.has("expediente") ? a.kase().id : null, null, "ACTIVOS", a.date("desde"), a.date("hasta"), null, 0, 40).items().stream()
                        .map(d -> Map.of("plazo", d.title(), "expediente", d.caseReference(), "asunto", d.caseTitle(), "vence", d.dueOn().toString(), "situacion", when(d.dueOn()), "estado", d.status(), "responsable", d.responsibleName())).toList(),
                opt("expediente", "string", "Referencia del expediente"), opt("desde", "string", "Fecha AAAA-MM-DD"), opt("hasta", "string", "Fecha AAAA-MM-DD"));
        read("consultar_tareas", "Consultar tareas", "Tareas abiertas.", "tasks.use", a -> tasks.list(null, null, a.has("expediente") ? a.kase().id : null, a.bool("solo_mias") ? Access.me() : null, "ABIERTAS", null, null, null, 0, 40).items().stream()
                        .map(t -> row("tarea", t.title(), "expediente", t.caseReference(), "asignada_a", t.assigneeName(), "prioridad", t.priority(), "vence", t.dueOn(), "estado", t.status())).toList(),
                opt("expediente", "string", "Referencia del expediente"), opt("solo_mias", "boolean", "Solo las asignadas a quien pregunta"));
        read("consultar_agenda", "Consultar agenda", "Citas, plazos y tareas entre dos fechas.", "calendar.use", a -> {
            LocalDate from = a.date("desde") == null ? LocalDate.now() : a.date("desde");
            return agenda.agenda(from, a.date("hasta") == null ? from.plusDays(7) : a.date("hasta"), null, null).stream().map(i -> row("tipo", i.kind(), "titulo", i.title(), "dia", i.day(), "hora", i.startsAt() == null ? null : i.startsAt().atZone(ZoneId.systemDefault()).toLocalTime().toString(), "expediente", i.caseReference(), "persona", i.userName())).toList();
        }, opt("desde", "string", "Fecha AAAA-MM-DD; por defecto hoy"), opt("hasta", "string", "Fecha AAAA-MM-DD; por defecto siete días después"));
        read("buscar_en_documentos", "Buscar en documentos", "Busca en el contenido de los documentos y devuelve fragmentos literales con documento y página. Úsala antes de afirmar qué dice un documento.", "documents.read", a -> retriever.search(a.str("consulta"), a.has("expediente") ? a.kase().id : null, null, 6),
                req("consulta", "string", "Qué se busca"), opt("expediente", "string", "Referencia del expediente para acotar la búsqueda"));
        read("listar_documentos", "Listar documentos", "Documentos de un expediente.", "documents.read", a -> documents.list(a.str("texto"), null, a.kase().id, null, null, null, null, null, 0, 40).items().stream().map(d -> row("id", d.id(), "nombre", d.name(), "categoria", d.category(), "fecha", d.createdAt(), "visibilidad", d.visibility())).toList(),
                req("expediente", "string", "Referencia del expediente"), opt("texto", "string", "Filtro por nombre o contenido"));
        read("consultar_facturas", "Consultar facturas", "Facturas y su situación de cobro.", "billing.read", a -> billing.invoices(a.str("texto"), null, a.has("expediente") ? a.kase().id : null, a.str("estado"), null, null, null, 0, 25).items().stream()
                        .map(i -> row("factura", i.fullNumber() == null ? "Borrador" : i.fullNumber(), "cliente", i.clientName(), "expediente", i.caseReference(), "fecha", i.issueDate(), "vence", i.dueDate(), "estado", i.overdue() ? "VENCIDA" : i.status(), "total", i.total(), "pendiente", "F1".equals(i.type()) ? i.total().subtract(i.paidAmount()) : 0)).toList(),
                opt("expediente", "string", "Referencia del expediente"), oneOf("estado", "Situación", false, "BORRADOR", "EMITIDA", "PARCIAL", "PAGADA", "VENCIDA", "RECTIFICADA"), opt("texto", "string", "Número o cliente"));

        // ---------- Escritura: siempre con confirmación ----------
        write("crear_cliente", "Crear cliente", "Propone dar de alta un cliente. Al confirmar se comprueban los conflictos de intereses.", "clients.write", a -> "Dar de alta al cliente " + a.name() + (a.has("nif") ? " (NIF " + a.str("nif") + ")" : ""), a -> {
            boolean company = "PERSONA_JURIDICA".equals(a.str("tipo"));
            var c = clients.create(new ClientService.Input(a.str("tipo"), company ? null : a.str("nombre"), company ? null : a.str("apellidos"), company ? a.str("nombre") : null, a.str("nif"), null, a.str("telefono"), a.str("correo"), null, null, null, null, null, null, null, "Asistente", Access.me(), a.str("notas"), null, null, null, null, null));
            return Map.of("id", c.getId(), "enlace", "/clientes/" + c.getId());
        }, oneOf("tipo", "Tipo de cliente", true, "PERSONA_FISICA", "PERSONA_JURIDICA", "AUTONOMO"), req("nombre", "string", "Nombre de pila o razón social"), opt("apellidos", "string", "Apellidos"), opt("nif", "string", "NIF, NIE o CIF"), opt("correo", "string", "Correo"), opt("telefono", "string", "Teléfono"), opt("notas", "string", "Notas"));
        write("crear_expediente", "Crear expediente", "Propone abrir un expediente a un cliente existente. Al confirmar se comprueban los conflictos de intereses.", "cases.write", a -> "Abrir el expediente «" + a.str("asunto") + "» para " + a.client().displayName, a -> {
            UUID area = db.one(UUID.class, "select id from practice_areas where active and f_norm(name) = f_norm(:n)", "n", a.str("area")).orElseThrow(() -> ApiException.invalid("Área no encontrada: " + a.str("area")));
            var k = cases.create(new CaseService.Input(a.str("asunto"), a.client().id, area, a.str("procedimiento"), null, null, null, null, null, null, null, null, Access.me(), null, null, null, a.str("descripcion"), null, null, null, null, null, null));
            return Map.of("id", k.getId(), "referencia", k.getReference(), "enlace", "/expedientes/" + k.getId());
        }, req("cliente", "string", "Nombre completo, NIF o id del cliente"), req("asunto", "string", "Título del asunto"), req("area", "string", "Área: Civil, Penal, Laboral, Familia, Mercantil…"), opt("procedimiento", "string", "Tipo de procedimiento"), opt("descripcion", "string", "Descripción"));
        write("registrar_actuacion", "Anotar en la bitácora", "Propone anotar una actuación en la bitácora de un expediente. Queda como nota interna.", "cases.content", a -> "Anotar en " + a.kase().reference + ": «" + a.str("titulo") + "»", a -> {
            UUID id = cases.addActivity(a.kase().id, new CaseService.ActivityInput(a.str("tipo") == null ? "GESTION" : a.str("tipo"), a.date("fecha") == null ? null : a.date("fecha").atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant(), a.str("titulo"), a.str("descripcion"), "INTERNA", null, null));
            return Map.of("id", id, "enlace", "/expedientes/" + a.kase().id + "/bitacora");
        }, req("expediente", "string", "Referencia del expediente"), req("titulo", "string", "Título de la actuación"), opt("descripcion", "string", "Detalle"), oneOf("tipo", "Tipo de actuación", false, "LLAMADA", "REUNION", "CORREO", "NOTIFICACION", "PRESENTACION", "RESOLUCION", "ESCRITO", "CONSULTA", "GESTION", "INTERNA"), opt("fecha", "string", "Fecha AAAA-MM-DD"));
        write("crear_tarea", "Crear tarea", "Propone crear una tarea.", "tasks.use", a -> "Crear la tarea «" + a.str("titulo") + "»" + (a.has("expediente") ? " en " + a.kase().reference : "") + (a.date("vence") == null ? "" : ", con vencimiento el " + Dates.es(a.date("vence"))), a -> {
            UUID id = tasks.create(new TaskService.Input(a.str("titulo"), a.str("descripcion"), a.has("expediente") ? a.kase().id : null, null, a.has("asignar_a") ? a.staff("asignar_a") : Access.me(), null, a.str("prioridad"), null, a.date("vence"), null, null));
            return Map.of("id", id, "enlace", "/tareas?abrir=" + id);
        }, req("titulo", "string", "Qué hay que hacer"), opt("descripcion", "string", "Detalle"), opt("expediente", "string", "Referencia del expediente"), opt("asignar_a", "string", "Nombre de la persona del despacho; por defecto quien pregunta"), oneOf("prioridad", "Prioridad", false, "BAJA", "MEDIA", "ALTA", "URGENTE"), opt("vence", "string", "Si la persona dice un día («el viernes», «mañana»), copie esa expresión sin convertirla. Si da una fecha, AAAA-MM-DD"));
        write("proponer_plazo", "Proponer plazo", "Propone un plazo procesal. Con código de regla, la calculadora del despacho obtiene el vencimiento. Siempre queda sin confirmar hasta que lo valide un profesional.", "deadlines.write",
                a -> "Proponer el plazo «" + a.str("titulo") + "» en " + a.kase().reference + (a.has("regla") ? ", calculado con la regla " + a.str("regla") + " desde el " + Dates.es(a.date("notificado")) : ", con vencimiento el " + Dates.es(a.date("vence"))), a -> {
                    DeadlineService.CalcRequest calc = null;
                    if (a.has("regla")) {
                        UUID rule = deadlines.rules(false).stream().filter(r -> r.code().equalsIgnoreCase(a.str("regla"))).findFirst().orElseThrow(() -> ApiException.invalid("Regla no encontrada")).id();
                        calc = new DeadlineService.CalcRequest(rule, a.date("notificado"), DeadlineCalculator.Mode.DIRECTA, null, null, null);
                    }
                    UUID id = deadlines.create(new DeadlineService.Input(a.kase().id, a.str("titulo"), calc, calc == null ? a.date("vence") : null, null, null, a.str("notas"), null, "IA", null));
                    return Map.of("id", id, "enlace", "/expedientes/" + a.kase().id + "/plazos");
                }, req("expediente", "string", "Referencia del expediente"), req("titulo", "string", "Nombre del plazo"), opt("regla", "string", "Código de regla obtenido con listar_reglas_plazo"), opt("notificado", "string", "Fecha de notificación AAAA-MM-DD; obligatoria con regla"), opt("vence", "string", "Vencimiento AAAA-MM-DD si no se usa regla"), opt("notas", "string", "Notas"));
        read("listar_reglas_plazo", "Reglas de plazos", "Reglas procesales configuradas, con su código y base legal.", "deadlines.read", a -> deadlines.rules(false).stream().map(r -> row("codigo", r.code(), "nombre", r.name(), "duracion", r.quantity() + " " + LegalReader.unit(r.unit(), r.quantity()), "base_legal", r.legalBasis())).toList());
        write("crear_cita", "Crear cita", "Propone una cita en la agenda.", "calendar.use", a -> "Agendar «" + a.str("titulo") + "» el " + Dates.es(a.time("inicio").toLocalDate()) + " a las " + a.time("inicio").toLocalTime() + (a.has("expediente") ? " (" + a.kase().reference + ")" : ""), a -> {
            Instant start = a.time("inicio").atZone(ZoneId.systemDefault()).toInstant();
            UUID id = agenda.create(new AppointmentService.Input(a.str("titulo"), a.str("tipo") == null ? "REUNION" : a.str("tipo"), start, a.num("minutos") == null ? null : start.plusSeconds(60L * a.num("minutos").intValue()), a.str("lugar"), a.has("expediente") ? a.kase().id : null, null, null, null, false, null, null));
            return Map.of("id", id, "enlace", "/agenda");
        }, req("titulo", "string", "Título"), req("inicio", "string", "Si la persona dice un día, copie la expresión con la hora («viernes 10:00»). Si da una fecha, AAAA-MM-DDTHH:MM"), opt("minutos", "integer", "Duración en minutos"), oneOf("tipo", "Tipo", false, "SENALAMIENTO", "VISTA", "REUNION", "LLAMADA", "PRESENTACION", "OTRO"), opt("lugar", "string", "Lugar"), opt("expediente", "string", "Referencia del expediente"));
        write("registrar_horas", "Registrar horas", "Propone registrar tiempo trabajado en un expediente.", "time.write", a -> "Registrar " + a.num("minutos").intValue() + " minutos de «" + a.str("actividad") + "» en " + a.kase().reference, a -> {
            UUID id = time.add(new TimeService.Input(a.kase().id, null, a.date("fecha") == null ? LocalDate.now() : a.date("fecha"), a.num("minutos").intValue(), a.str("actividad"), a.str("descripcion"), null, true));
            return Map.of("id", id, "enlace", "/expedientes/" + a.kase().id + "/economia");
        }, req("expediente", "string", "Referencia del expediente"), req("minutos", "integer", "Minutos"), req("actividad", "string", "Actividad"), opt("descripcion", "string", "Detalle"), opt("fecha", "string", "Fecha AAAA-MM-DD; por defecto hoy"));
        write("preparar_mensaje", "Preparar mensaje al cliente", "Prepara un borrador de mensaje para el cliente. Nunca se envía: una persona lo revisa y lo envía desde Comunicaciones.", "communications.use", a -> "Guardar un borrador de mensaje para el cliente de " + a.kase().reference + ": «" + a.str("asunto") + "»", a -> {
            UUID client = db.one(UUID.class, "select client_id from cases where id = :c", "c", a.kase().id).orElseThrow();
            UUID thread = db.insert("insert into communication_threads (channel, subject, client_id, case_id) values ('EMAIL', :s, :c, :k)", "s", a.str("asunto"), "c", client, "k", a.kase().id);
            db.run("insert into messages (thread_id, direction, author_id, recipient, body, status, ai_generated) values (:t, 'SALIENTE', :me, (select email from clients where id = :c), :b, 'BORRADOR', true)", "t", thread, "me", Access.me(), "c", client, "b", a.str("texto"));
            return Map.of("id", thread, "enlace", "/comunicaciones/" + thread);
        }, req("expediente", "string", "Referencia del expediente"), req("asunto", "string", "Asunto"), req("texto", "string", "Texto del mensaje"));
    }

    private List<Map<String, Object>> activity(UUID caseId, LocalDate from, LocalDate to) {
        record Row(LocalDate day, String type, String title, String reference, String person) {}
        ZoneId zone = ZoneId.systemDefault();
        List<Object> p = new java.util.ArrayList<>(List.of("me", Access.me()));
        StringBuilder q = new StringBuilder("select (x.occurred_at at time zone 'Europe/Madrid')::date as day, x.type, x.title, k.reference, u.full_name person from case_activities x join cases k on k.id = x.case_id left join users u on u.id = x.user_id where x.deleted_at is null and k.deleted_at is null and " + Access.caseScope("k"));
        if (caseId != null) and(q, p, " and x.case_id = :c", "c", caseId);
        if (from != null) and(q, p, " and x.occurred_at >= :f", "f", from.atStartOfDay(zone).toInstant());
        if (to != null) and(q, p, " and x.occurred_at < :t", "t", to.plusDays(1).atStartOfDay(zone).toInstant());
        return db.list(Row.class, q.append(" order by x.occurred_at desc limit 40").toString(), p.toArray()).stream().map(x -> row("fecha", x.day, "tipo", x.type, "actuacion", x.title, "expediente", x.reference, "persona", x.person)).toList();
    }

    private static void and(StringBuilder q, List<Object> p, String condition, String name, Object value) {
        q.append(condition);
        p.addAll(List.of(name, value));
    }

    /** Cada apartado exige su propio permiso: quien no ve tareas o importes tampoco los ve aquí. */
    private List<Map<String, Object>> missing(UUID caseId) {
        record Row(String kind, String detail, String reference, LocalDate day) {}
        String scope = " and k.deleted_at is null and " + Access.caseScope("k") + (caseId == null ? " and s.category <> 'CERRADO'" : " and k.id = :c");
        String join = " join cases k on k.id = x.case_id join case_statuses s on s.id = k.status_id where ";
        List<String> parts = new java.util.ArrayList<>();
        if (Auth.can("tasks.use")) parts.add("select 'Tarea pendiente' kind, x.title detail, k.reference, x.due_on as day from tasks x" + join + "x.deleted_at is null and x.status not in ('COMPLETADA','CANCELADA') and f_norm(x.title) ~ 'document|justificante|certificad|padron|empadron|contrato|poder|informe|escritura|nomina|factura'" + scope);
        if (Auth.can("billing.read")) {
            parts.add("select 'Hoja de encargo sin firmar', x.title, k.reference, null::date from engagement_letters x" + join + "x.status in ('BORRADOR','PENDIENTE_FIRMA')" + scope);
            parts.add("select 'Gasto sin justificante', x.description, k.reference, x.incurred_on from expenses x" + join + "x.deleted_at is null and x.document_id is null" + scope);
        }
        if (Auth.can("documents.read")) parts.add("select 'Documento sin texto legible', x.name, k.reference, x.created_at::date from documents x join document_versions v on v.document_id = x.id and v.version_no = x.current_version" + join + "x.deleted_at is null and v.text_status in ('SIN_TEXTO','ERROR') and " + Access.documentScope("x") + scope);
        if (parts.isEmpty()) return List.of();
        List<Object> p = new java.util.ArrayList<>(List.of("me", Access.me()));
        if (caseId != null) p.addAll(List.of("c", caseId));
        return db.list(Row.class, "select * from (" + String.join(" union all ", parts) + ") q order by reference, kind, day nulls last limit 60", p.toArray()).stream().map(x -> row("que", x.kind, "detalle", x.detail, "expediente", x.reference, "fecha", x.day)).toList();
    }

    /** Con palabras: los modelos comparan mal las fechas, y aquí un error cuesta un plazo. */
    private static String when(LocalDate day) {
        long n = java.time.temporal.ChronoUnit.DAYS.between(LocalDate.now(), day);
        return n == 0 ? "VENCE HOY" : n > 0 ? "por vencer, " + (n == 1 ? "mañana" : "dentro de " + n + " días") : "VENCIDO hace " + (n == -1 ? "un día" : -n + " días");
    }

    private static Map<String, Object> row(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], kv[i + 1]);
        return m;
    }

    private void read(String name, String title, String description, String permission, Function<Args, Object> run, Prop... props) {
        tools.put(name, new Tool(name, title, description, permission, false, schema(props), null, run));
    }

    private void write(String name, String title, String description, String permission, Function<Args, String> describe, Function<Args, Object> run, Prop... props) {
        tools.put(name, new Tool(name, title, description + " Requiere que la persona lo confirme en Folio.", permission, true, schema(props), describe, run));
    }

    private static Map<String, Object> schema(Prop... props) {
        Map<String, Object> p = new LinkedHashMap<>();
        for (Prop x : props) {
            Map<String, Object> d = new LinkedHashMap<>(Map.of("type", x.type, "description", x.description));
            if (x.options != null) d.put("enum", x.options);
            p.put(x.name, d);
        }
        return new LinkedHashMap<>(Map.of("type", "object", "properties", p, "required", java.util.Arrays.stream(props).filter(Prop::required).map(Prop::name).toList(), "additionalProperties", false));
    }

    // ---------- Permisos ----------
    public List<Tool> all() {
        return List.copyOf(tools.values());
    }

    /** Permiso del perfil y, además, que el despacho no haya retirado la herramienta a ese rol. */
    public List<Tool> allowed(boolean writes) {
        List<String> denied = db.list(String.class, "select tool from ai_tool_permissions where role_id = :r and not allowed", "r", Auth.user().roleId());
        return tools.values().stream().filter(t -> Auth.can(t.permission) && (writes || !t.write) && !denied.contains(t.name)).toList();
    }

    public Tool require(String name, boolean writes) {
        return allowed(writes).stream().filter(t -> t.name.equals(name)).findFirst().orElseThrow(() -> ApiException.forbidden("La herramienta «" + name + "» no existe o no está permitida para su perfil"));
    }

    // ---------- Argumentos ----------
    public Args args(Tool t, Map<String, Object> raw) {
        Map<String, Object> in = calendar(raw == null ? Map.of() : raw);
        @SuppressWarnings("unchecked") Map<String, Map<String, Object>> props = (Map<String, Map<String, Object>>) t.schema.get("properties");
        @SuppressWarnings("unchecked") List<String> required = (List<String>) t.schema.get("required");
        for (String r : required) if (in.get(r) == null || in.get(r).toString().isBlank()) throw ApiException.invalid("Falta el argumento «" + r + "»");
        for (var e : in.entrySet()) {
            Map<String, Object> p = props.get(e.getKey());
            if (p == null) throw ApiException.invalid("Argumento desconocido: " + e.getKey());
            Object v = e.getValue();
            if (v == null) continue;
            boolean ok = switch ((String) p.get("type")) {
                case "integer" -> v instanceof Number n && n.doubleValue() == Math.rint(n.doubleValue());
                case "boolean" -> v instanceof Boolean;
                default -> v instanceof String s && s.length() <= 8000;
            };
            if (!ok) throw ApiException.invalid("El argumento «" + e.getKey() + "» no tiene el formato esperado");
            if (p.get("enum") instanceof List<?> options && !options.contains(v)) throw ApiException.invalid("Valor no admitido en «" + e.getKey() + "». Use: " + String.join(", ", options.stream().map(String::valueOf).toList()));
        }
        return new Args(in);
    }

    private static final java.util.regex.Pattern HOUR = java.util.regex.Pattern.compile("\\b(\\d{1,2})(?:[:.](\\d{2}))?\\s*(?:h|horas)?$");

    /**
     * Los modelos fallan al convertir «el viernes» en fecha. Se admite la expresión tal cual y la calcula el servidor, ya al proponer:
     * si se confirmara al día siguiente, «mañana» sería otro día.
     */
    private static Map<String, Object> calendar(Map<String, Object> raw) {
        Map<String, Object> in = new LinkedHashMap<>(raw);
        if (in.get("vence") instanceof String s && !s.matches("\\d{4}-\\d{2}-\\d{2}")) {
            LocalDate d = LocalAssistant.date(LegalReader.plain(s));
            if (d != null) in.put("vence", d.toString());
        }
        if (in.get("inicio") instanceof String s && !s.matches("\\d{4}-\\d{2}-\\d{2}T.*")) {
            String text = LegalReader.plain(s).trim();
            LocalDate d = LocalAssistant.date(text);
            var h = HOUR.matcher(text);
            if (d != null && h.find() && Integer.parseInt(h.group(1)) < 24) in.put("inicio", d + "T" + String.format("%02d:%s", Integer.parseInt(h.group(1)), h.group(2) == null ? "00" : h.group(2)));
        }
        return in;
    }

    public final class Args {
        final Map<String, Object> raw;
        private CaseRef kase;
        private ClientRef client;

        Args(Map<String, Object> raw) {
            this.raw = raw;
        }

        boolean has(String n) {
            return raw.get(n) != null && !raw.get(n).toString().isBlank();
        }

        String str(String n) {
            return has(n) ? raw.get(n).toString().trim() : null;
        }

        boolean bool(String n) {
            return Boolean.TRUE.equals(raw.get(n));
        }

        BigDecimal num(String n) {
            return has(n) ? new BigDecimal(raw.get(n).toString()) : null;
        }

        String name() {
            return str("nombre") + (has("apellidos") ? " " + str("apellidos") : "");
        }

        LocalDate date(String n) {
            if (!has(n)) return null;
            try {
                return LocalDate.parse(str(n));
            } catch (DateTimeParseException e) {
                throw ApiException.invalid("La fecha «" + n + "» debe tener el formato AAAA-MM-DD");
            }
        }

        LocalDateTime time(String n) {
            try {
                return LocalDateTime.parse(str(n));
            } catch (DateTimeParseException e) {
                throw ApiException.invalid("«" + n + "» debe tener el formato AAAA-MM-DDTHH:MM");
            }
        }

        CaseRef kase() {
            if (kase == null) kase = caseRef(str("expediente"));
            return kase;
        }

        ClientRef client() {
            if (client == null) {
                List<ClientRef> c = db.list(ClientRef.class, "select c.id, c.display_name from clients c where c.deleted_at is null and (c.id::text = :v or c.tax_id = upper(:v) or f_norm(c.display_name) = f_norm(:v)) and " + Access.clientScope("c") + " limit 2", "v", str("cliente"), "me", Access.me());
                if (c.size() != 1) throw ApiException.invalid(c.isEmpty() ? "No hay ningún cliente llamado «" + str("cliente") + "»" : "Hay varios clientes con ese nombre: use el NIF");
                client = c.getFirst();
            }
            return client;
        }

        UUID staff(String n) {
            List<UUID> u = db.list(UUID.class, "select u.id from users u join memberships m on m.user_id = u.id where m.active and m.client_id is null and f_norm(u.full_name) like '%' || f_norm(:n) || '%' limit 2", "n", str(n));
            if (u.size() != 1) throw ApiException.invalid(u.isEmpty() ? "No hay nadie del despacho llamado «" + str(n) + "»" : "Hay varias personas con ese nombre: indique el nombre completo");
            return u.getFirst();
        }
    }

    CaseRef caseRef(String v) {
        Auth.require("cases.read");
        return db.one(CaseRef.class, "select c.id, c.reference, c.title from cases c where c.deleted_at is null and (c.reference = :v or c.id::text = :v) and " + Access.caseScope("c"), "v", v, "me", Access.me()).orElseThrow(() -> ApiException.invalid("No existe el expediente «" + v + "» o no tiene acceso"));
    }

    /** Valida y resuelve todo antes de proponer, para que la persona confirme algo ejecutable. */
    public String describe(Tool t, Args a) {
        if (t.name.equals("proponer_plazo") && (a.has("regla") ? a.date("notificado") == null : a.date("vence") == null)) throw ApiException.invalid("Indique una regla con su fecha de notificación, o un vencimiento");
        StringBuilder b = new StringBuilder(t.describe.apply(a));
        // Quien confirma ve todo lo que se va a guardar, también lo que la IA haya añadido por su cuenta.
        a.raw.forEach((name, value) -> {
            if (value == null || value.toString().isBlank() || SHOWN.contains(name) || b.indexOf(value.toString()) >= 0) return;
            b.append("\n").append(Character.toUpperCase(name.charAt(0))).append(name.substring(1).replace('_', ' ')).append(": ").append(Boolean.TRUE.equals(value) ? "sí" : value);
        });
        return b.toString();
    }

    /** Ya van en la primera línea, con otro formato. */
    private static final java.util.Set<String> SHOWN = java.util.Set.of("expediente", "cliente", "vence", "inicio", "regla", "notificado");

    static String json(Object o) {
        String s = Json.write(o);
        return s.length() > 24_000 ? s.substring(0, 24_000) + "… [resultado recortado]" : s;
    }
}
