package es.folio.automation;

import es.folio.agenda.Notifications;
import es.folio.billing.EngagementService;
import es.folio.common.Db;
import es.folio.common.Json;
import es.folio.tenant.TenantContext;
import es.folio.tenant.TenantRunner;
import jakarta.annotation.PreDestroy;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import tools.jackson.databind.JsonNode;

/**
 * Ejecuta las reglas cuando el hecho ya está confirmado. Cada regla actúa una sola vez por hecho
 * (restricción única rule_id + event_key). Ninguna acción envía nada fuera del despacho: preparan
 * tareas, avisos y borradores que revisa una persona.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AutomationEngine {
    public static final Map<String, String> EVENTS = Map.ofEntries(Map.entry("CLIENTE_CREADO", "Se da de alta un cliente"), Map.entry("EXPEDIENTE_ABIERTO", "Se abre un expediente"), Map.entry("EXPEDIENTE_CERRADO", "Se cierra un expediente"),
            Map.entry("NOTIFICACION_IMPORTADA", "Se importa una notificación judicial"), Map.entry("PLAZO_PROXIMO", "Se acerca un plazo"), Map.entry("PRESUPUESTO_ACEPTADO", "Se acepta un presupuesto"), Map.entry("FACTURA_VENCIDA", "Vence una factura sin cobrar"),
            Map.entry("DOCUMENTO_COMPARTIDO", "Se comparte un documento"), Map.entry("DOCUMENTO_RECIBIDO", "El cliente aporta un documento"), Map.entry("MENSAJE_RECIBIDO", "Se recibe un mensaje"));
    public static final Map<String, String> ACTIONS = Map.of("CREAR_TAREA", "Crear una tarea", "NOTIFICAR", "Avisar al responsable", "PREPARAR_HOJA_ENCARGO", "Preparar la hoja de encargo", "BORRADOR_RECORDATORIO", "Preparar un recordatorio de cobro (borrador)");
    private final Db db;
    private final TenantRunner tenants;
    private final Notifications notifications;
    private final EngagementService engagements;
    private final ExecutorService pool = Executors.newFixedThreadPool(3, r -> Thread.ofPlatform().daemon().name("automatizaciones-", 0).unstarted(r));

    record Rule(UUID id, String name, JsonNode conditions, JsonNode actions, UUID ownerId) {}

    /** Fuera del hilo de la petición: así no retiene dos conexiones a la vez. */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    void on(DomainEvent e) {
        UUID org = TenantContext.get().orgId();
        if (org != null) pool.submit(() -> handle(org, e));
    }

    public void handle(UUID org, DomainEvent e) {
        List<Rule> rules = tenants.inOrg(org, null, () -> db.list(Rule.class, "select id, name, conditions, actions, owner_id from automation_rules where active and event = :e", "e", e.type()));
        for (Rule r : rules) {
            String key = e.type() + ":" + e.entityId() + ":" + e.occurrence();
            try {
                tenants.runInOrg(org, null, () -> run(r, e, key));
            } catch (RuntimeException ex) {
                log.error("Automatización «{}» fallida", r.name, ex);
                tenants.runInOrg(org, null, () -> db.run("insert into automation_executions (rule_id, event_key, status, detail) values (:r, :k, 'ERROR', :d) on conflict (rule_id, event_key) do update set status = 'ERROR', detail = excluded.detail", "r", r.id, "k", key, "d", "No se completó: " + ex.getClass().getSimpleName()));
            }
        }
    }

    private void run(Rule r, DomainEvent e, String key) {
        if (db.run("insert into automation_executions (rule_id, event_key, status) values (:r, :k, 'EN_CURSO') on conflict do nothing", "r", r.id, "k", key) == 0) return;
        String status = "OMITIDA";
        String detail = "No cumple las condiciones";
        if (matches(r.conditions, e.data())) {
            StringBuilder done = new StringBuilder();
            for (JsonNode a : r.actions) done.append(done.isEmpty() ? "" : "; ").append(act(r, a, e));
            status = "OK";
            detail = done.toString();
        }
        db.run("update automation_executions set status = :s, detail = :d where rule_id = :r and event_key = :k", "s", status, "d", detail, "r", r.id, "k", key);
    }

    static boolean matches(JsonNode conditions, Map<String, Object> data) {
        for (JsonNode c : conditions) {
            String actual = String.valueOf(data.getOrDefault(c.path("field").asString(), "")).toLowerCase(Locale.ROOT);
            String value = c.path("value").asString("").toLowerCase(Locale.ROOT);
            boolean ok = switch (c.path("op").asString("IGUAL")) {
                case "DISTINTO" -> !actual.equals(value);
                case "CONTIENE" -> actual.contains(value);
                default -> actual.equals(value);
            };
            if (!ok) return false;
        }
        return true;
    }

    private boolean active(UUID user) {
        return user != null && db.count("select count(*) from memberships where user_id = :u and active and client_id is null", "u", user) > 0;
    }

    /** Quien responde del asunto y sigue en el despacho; si nadie de ellos sigue, un administrador. Nunca alguien dado de baja: no lo vería. */
    private UUID recipient(Object responsible, Object user, UUID owner, UUID client) {
        for (Object o : new Object[] {responsible, user, owner}) if (o instanceof UUID u && active(u)) return u;
        return db.one(UUID.class, """
                select m.user_id from memberships m join roles r on r.id = m.role_id left join clients c on c.id = :c
                where m.active and m.client_id is null and (m.user_id in (c.responsible_id, c.created_by) or r.code = 'ADMIN')
                order by m.user_id = c.responsible_id desc nulls last, m.user_id = c.created_by desc nulls last, m.created_at limit 1""", "c", client).orElseThrow();
    }

    private String act(Rule r, JsonNode a, DomainEvent e) {
        Map<String, Object> d = e.data();
        UUID caseId = (UUID) d.get("caseId");
        UUID clientId = (UUID) d.get("clientId");
        UUID who = recipient(d.get("responsibleId"), d.get("userId"), r.ownerId, clientId);
        String title = fill(a.path("title").asString(r.name), d);
        switch (a.path("type").asString()) {
            case "CREAR_TAREA" -> {
                UUID chosen = a.path("assigneeId").isString() ? UUID.fromString(a.path("assigneeId").asString()) : null;
                UUID assignee = active(chosen) ? chosen : who;
                LocalDate due = a.path("dueInDays").isNumber() ? LocalDate.now().plusDays(a.path("dueInDays").asInt()) : null;
                UUID id = db.insert("insert into tasks (title, description, case_id, client_id, assignee_id, priority, due_on, origin, created_by) values (:t, :d, :c, :cl, :a, :p, :due, 'AUTOMATIZACION', :a)",
                        "t", title.length() > 250 ? title.substring(0, 250) : title, "d", "Creada por la automatización «" + r.name + "»", "c", caseId, "cl", caseId == null ? clientId : null, "a", assignee, "p", a.path("priority").asString("MEDIA"), "due", due);
                notifications.send(assignee, "TAREA", "Nueva tarea: " + title, null, "/tareas?abrir=" + id, "tarea-" + id);
                return "Tarea creada: " + title + (chosen != null && !chosen.equals(assignee) ? " (reasignada: la persona elegida ya no está activa)" : "");
            }
            case "NOTIFICAR" -> {
                notifications.send(who, "AUTOMATIZACION", title, r.name, caseId == null ? null : "/expedientes/" + caseId, r.id + ":" + e.entityId() + ":" + e.occurrence());
                return "Aviso enviado";
            }
            case "PREPARAR_HOJA_ENCARGO" -> {
                engagements.fromBudget(e.entityId(), who);
                notifications.send(who, "AUTOMATIZACION", "Hoja de encargo preparada para revisar", String.valueOf(d.get("name")), "/facturacion/encargos", r.id + ":" + e.entityId());
                return "Hoja de encargo en borrador";
            }
            case "BORRADOR_RECORDATORIO" -> {
                return reminder(e.entityId(), clientId, caseId, who);
            }
            default -> throw new IllegalStateException("Acción desconocida");
        }
    }

    record Debt(String fullNumber, String customerName, String email, java.math.BigDecimal pending, LocalDate dueDate, String iban, String org) {}

    private String reminder(UUID invoice, UUID client, UUID caseId, UUID who) {
        Debt x = db.one(Debt.class, "select i.full_number, i.customer_name, c.email, i.total - i.paid_amount pending, i.due_date, o.iban, coalesce(o.legal_name, o.name) org from invoices i join clients c on c.id = i.client_id join organizations o on o.id = i.org_id where i.id = :i", "i", invoice).orElseThrow();
        UUID thread = db.insert("insert into communication_threads (channel, subject, client_id, case_id, created_by) values ('EMAIL', :s, :c, :k, :u)", "s", "Recordatorio de pago de la factura " + x.fullNumber, "c", client, "k", caseId, "u", who);
        String body = "Estimado/a " + x.customerName + ":\n\nLe recordamos que la factura " + x.fullNumber + ", con vencimiento el " + es.folio.common.Dates.es(x.dueDate) + ", tiene un importe pendiente de " + es.folio.billing.Money.eur(x.pending) + "."
                + (x.iban == null ? "" : "\n\nPuede realizar el pago por transferencia a la cuenta " + x.iban + ".") + "\n\nSi ya lo ha efectuado, le rogamos que no tenga en cuenta este mensaje.\n\nUn saludo,\n" + x.org;
        db.run("insert into messages (thread_id, direction, author_id, recipient, body, status) values (:t, 'SALIENTE', :a, :r, :b, 'BORRADOR')", "t", thread, "a", who, "r", x.email, "b", body);
        return "Recordatorio preparado en borrador";
    }

    static String fill(String template, Map<String, Object> data) {
        String s = template;
        for (var x : data.entrySet()) s = s.replace("{{" + x.getKey() + "}}", String.valueOf(x.getValue()));
        return s.replaceAll("\\{\\{[^}]*}}", "").trim();
    }

    /** Valida antes de guardar para no descubrir reglas rotas en ejecución. */
    public static void validate(String event, Object actions) {
        if (!EVENTS.containsKey(event)) throw es.folio.common.ApiException.field("event", "Evento no válido");
        JsonNode list = Json.read(Json.write(actions));
        if (!list.isArray() || list.isEmpty()) throw es.folio.common.ApiException.field("actions", "Añada al menos una acción");
        for (JsonNode a : list) {
            String t = a.path("type").asString("");
            if (!ACTIONS.containsKey(t)) throw es.folio.common.ApiException.field("actions", "Acción no válida");
            if ((t.equals("CREAR_TAREA") || t.equals("NOTIFICAR")) && a.path("title").asString("").isBlank()) throw es.folio.common.ApiException.field("actions", "Indique el texto de la acción");
            if (t.equals("CREAR_TAREA") && !List.of("BAJA", "MEDIA", "ALTA", "URGENTE").contains(a.path("priority").asString("MEDIA"))) throw es.folio.common.ApiException.field("actions", "Prioridad no válida");
            if (t.equals("PREPARAR_HOJA_ENCARGO") && !event.equals("PRESUPUESTO_ACEPTADO")) throw es.folio.common.ApiException.field("actions", "La hoja de encargo solo se prepara al aceptar un presupuesto");
            if (t.equals("BORRADOR_RECORDATORIO") && !event.equals("FACTURA_VENCIDA")) throw es.folio.common.ApiException.field("actions", "El recordatorio de cobro solo se prepara cuando vence una factura");
        }
    }

    @PreDestroy
    void stop() {
        pool.shutdown();
    }
}
