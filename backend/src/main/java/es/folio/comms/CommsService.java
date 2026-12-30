package es.folio.comms;

import es.folio.agenda.Notifications;
import es.folio.audit.Audit;
import es.folio.common.ApiException;
import es.folio.common.Db;
import es.folio.common.Mailer;
import es.folio.common.Page;
import es.folio.documents.DocumentService;
import es.folio.integrations.WhatsApp;
import es.folio.security.Access;
import es.folio.security.Auth;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/** Bandeja única. Todo lo que sale hacia un cliente nace como borrador y lo envía una persona. */
@Slf4j
@Service
@RequiredArgsConstructor
public class CommsService {
    private final Db db;
    private final Access access;
    private final Audit audit;
    private final Mailer mailer;
    private final WhatsApp whatsapp;
    private final ClientNotifier clients;
    private final Notifications notifications;
    private final DocumentService documents;
    private final TransactionTemplate tx;
    private final org.springframework.context.ApplicationEventPublisher events;

    public record ThreadInput(@Pattern(regexp = "EMAIL|WHATSAPP|PORTAL|INTERNO", message = "Canal no válido") @NotBlank(message = "Elija el canal") String channel, @NotBlank(message = "Indique el asunto") @Size(max = 250) String subject, UUID clientId, UUID caseId, @Size(max = 20_000) String body, List<UUID> documentIds) {}
    public record MessageInput(@NotBlank(message = "Escriba el mensaje") @Size(max = 20_000, message = "Máximo 20.000 caracteres") String body, boolean internal, List<UUID> documentIds) {}
    public record Row(UUID id, String channel, String subject, UUID clientId, String clientName, UUID caseId, String caseReference, String status, boolean awaitingReply, Instant lastMessageAt, String lastBody, int drafts) {}
    public record Message(UUID id, String direction, String authorName, String recipient, String body, String status, boolean aiGenerated, String approvedByName, Instant sentAt, String error, Instant createdAt, List<String> documents, List<UUID> documentIds) {}
    record Outgoing(UUID id, UUID threadId, String channel, String subject, UUID clientId, UUID caseId, String body, String recipient, String email, String phone) {}

    private static final String COLS = "t.id, t.channel, t.subject, t.client_id, c.display_name client_name, t.case_id, k.reference case_reference, t.status, t.awaiting_reply, t.last_message_at, (select left(m.body, 160) from messages m where m.thread_id = t.id order by m.created_at desc limit 1) last_body, (select count(*) from messages m where m.thread_id = t.id and m.status = 'BORRADOR')::int drafts";
    private static final String FROM = "communication_threads t left join clients c on c.id = t.client_id left join cases k on k.id = t.case_id";

    /** Sin expediente: su autor o quien lleva al cliente. */
    /** Conversaciones que puede ver quien pregunta, sobre el alias t. */
    public static String scope() {
        return "(" + Access.optionalCaseScope("t", "created_by") + " or (t.case_id is null and t.client_id is not null and exists (select 1 from clients sc2 where sc2.id = t.client_id and sc2.responsible_id = :me)))";
    }

    public Page<Row> list(String q, String channel, String status, UUID clientId, UUID caseId, Boolean awaiting, Boolean drafts, LocalDate from, LocalDate to, int page, int size) {
        return db.query(COLS, FROM).where(scope(), "me", Access.me()).eq("t.channel = :channel", "channel", channel).eq("t.status = :status", "status", status).eq("t.client_id = :client", "client", clientId).eq("t.case_id = :case", "case", caseId)
                .when(Boolean.TRUE.equals(awaiting), "t.awaiting_reply").when(Boolean.TRUE.equals(drafts), "exists (select 1 from messages m where m.thread_id = t.id and m.status = 'BORRADOR')")
                .eq("t.last_message_at >= :from", "from", from == null ? null : from.atStartOfDay(ZoneId.systemDefault()).toInstant()).eq("t.last_message_at < :to", "to", to == null ? null : to.plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant())
                .when(q != null && !q.isBlank(), "(f_norm(t.subject) like '%' || f_norm(:q) || '%' or exists (select 1 from messages m where m.thread_id = t.id and m.tsv @@ websearch_to_tsquery('public.es_unaccent', :q)))", "q", q)
                .order(null, Map.of(), "t.last_message_at desc").page(Row.class, page, size);
    }

    public Row thread(UUID id) {
        return db.one(Row.class, "select " + COLS + " from " + FROM + " where t.id = :id and " + scope(), "id", id, "me", Access.me()).orElseThrow(() -> ApiException.notFound("Conversación"));
    }

    public List<Message> messages(UUID id) {
        thread(id);
        return db.list(Message.class, """
                select m.id, m.direction, a.full_name author_name, m.recipient, m.body, m.status, m.ai_generated, p.full_name approved_by_name, m.sent_at, m.error, m.created_at,
                array(select d.name from message_documents md join documents d on d.id = md.document_id where md.message_id = m.id order by d.name) documents, array(select d.id from message_documents md join documents d on d.id = md.document_id where md.message_id = m.id order by d.name) document_ids
                from messages m left join users a on a.id = m.author_id left join users p on p.id = m.approved_by where m.thread_id = :t order by m.created_at""", "t", id);
    }

    @Transactional
    public UUID create(ThreadInput in) {
        Auth.require("communications.use");
        UUID client = in.clientId;
        if (in.caseId != null) {
            access.requireCase(in.caseId);
            client = db.one(UUID.class, "select client_id from cases where id = :c", "c", in.caseId).orElseThrow();
        } else if (client != null) access.requireClient(client);
        boolean internal = "INTERNO".equals(in.channel);
        if (!internal && client == null) throw ApiException.field("clientId", "Elija el cliente");
        UUID id = db.insert("insert into communication_threads (channel, subject, client_id, case_id) values (:ch, :s, :c, :k)", "ch", in.channel, "s", in.subject.trim(), "c", client, "k", in.caseId);
        if (in.body != null && !in.body.isBlank()) add(id, new MessageInput(in.body, internal, in.documentIds), false);
        audit.log("CREAR", "CONVERSACION", id, "Conversación: " + in.subject);
        return id;
    }

    /** Un mensaje externo queda como borrador; una nota interna se guarda directamente. */
    @Transactional
    public UUID add(UUID threadId, MessageInput in, boolean ai) {
        Auth.require("communications.use");
        Row t = thread(threadId);
        boolean internal = in.internal || "INTERNO".equals(t.channel);
        UUID id = db.insert("insert into messages (thread_id, direction, author_id, body, status, ai_generated) values (:t, :d, :me, :b, :s, :ai)", "t", threadId, "d", internal ? "INTERNO" : "SALIENTE", "me", Access.me(), "b", in.body.trim(), "s", internal ? "ENVIADO" : "BORRADOR", "ai", ai && !internal);
        for (UUID d : in.documentIds == null ? List.<UUID>of() : in.documentIds) {
            access.requireDocument(d);
            if (!internal && db.count("select count(*) from documents where id = :d and client_id = :c", "d", d, "c", t.clientId) == 0) throw ApiException.field("documentIds", "Solo puede adjuntar documentos de este cliente");
            db.run("insert into message_documents (message_id, document_id) values (:m, :d) on conflict do nothing", "m", id, "d", d);
        }
        if (!internal && "WHATSAPP".equals(t.channel) && in.documentIds != null && !in.documentIds.isEmpty()) throw ApiException.field("documentIds", "Por WhatsApp no se envían documentos. Use el portal o el correo");
        db.run("update communication_threads set last_message_at = now() where id = :t", "t", threadId);
        return id;
    }

    private UUID draft(UUID id) {
        UUID t = db.one(UUID.class, "select thread_id from messages where id = :id and status in ('BORRADOR','ERROR')", "id", id).orElseThrow(() -> ApiException.conflict("El mensaje ya no es un borrador"));
        thread(t);
        return t;
    }

    @Transactional
    public void edit(UUID id, String body) {
        Auth.require("communications.use");
        draft(id);
        db.run("update messages set body = :b where id = :id and status in ('BORRADOR','ERROR')", "b", body.trim(), "id", id);
    }

    @Transactional
    public void discard(UUID id) {
        Auth.require("communications.use");
        draft(id);
        db.run("delete from messages where id = :id and status in ('BORRADOR','ERROR')", "id", id);
    }

    /** Aprobar y enviar. Se reserva antes de salir a la red: pulsar dos veces no envía dos mensajes. */
    public Message send(UUID id) {
        Auth.require("communications.use");
        UUID thread = draft(id);
        Outgoing o = db.one(Outgoing.class, "select m.id, m.thread_id, t.channel, t.subject, t.client_id, t.case_id, m.body, m.recipient, c.email, c.phone from messages m join communication_threads t on t.id = m.thread_id left join clients c on c.id = t.client_id where m.id = :id", "id", id).orElseThrow();
        List<UUID> docs = db.list(UUID.class, "select document_id from message_documents where message_id = :m", "m", id);
        if ("EMAIL".equals(o.channel) && (o.email == null || o.email.isBlank())) throw ApiException.invalid("El cliente no tiene correo electrónico");
        String phone = "WHATSAPP".equals(o.channel) ? WhatsApp.phone(o.phone) : null;
        if (phone != null && whatsapp.active() && db.count("select count(*) from messages where thread_id = :t and direction = 'ENTRANTE' and sent_at > now() - interval '24 hours'", "t", o.threadId) == 0) throw ApiException.invalid("WhatsApp solo permite texto libre en las 24 horas siguientes al último mensaje del cliente");
        if ("PORTAL".equals(o.channel) && !docs.isEmpty()) Auth.require("documents.share");
        String to = phone != null ? phone : "EMAIL".equals(o.channel) ? o.email : null;
        tx.executeWithoutResult(s -> {
            if (db.run("update messages set status = 'ENVIADO', approved_by = :me, approved_at = now(), sent_at = now(), recipient = :r, error = null where id = :id and status in ('BORRADOR','ERROR')", "me", Access.me(), "r", to, "id", id) == 0) throw ApiException.conflict("El mensaje ya se ha enviado");
            db.run("update communication_threads set awaiting_reply = false, last_message_at = now() where id = :t", "t", thread);
            if ("PORTAL".equals(o.channel)) {
                docs.forEach(d -> documents.share(d, true));
                clients.notify(o.clientId, "MENSAJE", "Nuevo mensaje: " + o.subject, "/portal/mensajes?abrir=" + thread, "msg-" + id);
            }
            if (o.caseId != null) db.run("insert into case_activities (case_id, type, occurred_at, title, user_id, idempotency_key) values (:c, 'CORREO', now(), :t, :me, :k) on conflict do nothing", "c", o.caseId, "t", "Mensaje al cliente: " + o.subject, "me", Access.me(), "k", "msg-" + id);
            audit.log("ENVIAR", "MENSAJE", id, "Mensaje por " + o.channel.toLowerCase() + ": " + o.subject);
        });
        if (!"PORTAL".equals(o.channel)) {
            try {
                boolean real;
                if (phone != null) {
                    real = whatsapp.active();
                    if (real) whatsapp.send(phone, o.body);
                } else {
                    List<Mailer.Attachment> files = docs.stream().map(d -> {
                        access.requireDocument(d);
                        DocumentService.Content c = documents.current(d);
                        return new Mailer.Attachment(c.fileName(), c.mime(), c.data());
                    }).toList();
                    real = mailer.send(o.email, o.subject, o.body, files) == Mailer.Result.ENVIADO;
                }
                if (!real) db.run("update messages set status = 'SIMULADO' where id = :id", "id", id);
            } catch (RuntimeException e) {
                log.warn("Fallo al enviar un mensaje por {}: {}", o.channel, e.getClass().getSimpleName());
                db.run("update messages set status = 'ERROR', sent_at = null, error = :e where id = :id", "e", e instanceof ApiException || e instanceof IllegalStateException ? e.getMessage() : "El servidor de correo no ha aceptado el mensaje", "id", id);
            }
        }
        return messages(thread).stream().filter(m -> m.id.equals(id)).findFirst().orElseThrow();
    }

    /** Anota lo recibido por un canal sin conexión automática. */
    @Transactional
    public UUID received(UUID threadId, String body) {
        Auth.require("communications.use");
        Row t = thread(threadId);
        if ("PORTAL".equals(t.channel) || "INTERNO".equals(t.channel)) throw ApiException.invalid("En este canal las respuestas llegan solas");
        UUID id = db.insert("insert into messages (thread_id, direction, body, status, sent_at) values (:t, 'ENTRANTE', :b, 'RECIBIDO', now())", "t", threadId, "b", body.trim());
        db.run("update communication_threads set awaiting_reply = true, last_message_at = now() where id = :t", "t", threadId);
        incoming(threadId, id);
        return id;
    }

    /** Lanza las automatizaciones de «Se recibe un mensaje». */
    public void incoming(UUID thread, UUID message) {
        Map<String, Object> data = new java.util.HashMap<>();
        db.maps("select t.subject as name, t.channel, t.client_id, t.case_id, coalesce(k.responsible_id, c.responsible_id, t.created_by) responsible_id from communication_threads t left join clients c on c.id = t.client_id left join cases k on k.id = t.case_id where t.id = :t", "t", thread).getFirst().forEach((k, v) -> {
            if (v != null) data.put(k, v);
        });
        events.publishEvent(new es.folio.automation.DomainEvent("MENSAJE_RECIBIDO", message, data));
    }

    @Transactional
    public void close(UUID id, boolean closed) {
        Auth.require("communications.use");
        thread(id);
        db.run("update communication_threads set status = :s, awaiting_reply = awaiting_reply and :o where id = :id", "s", closed ? "CERRADO" : "ABIERTO", "o", !closed, "id", id);
    }

    // ---------- Portal ----------
    public List<Row> clientThreads(UUID clientId) {
        return db.list(Row.class, "select t.id, t.channel, t.subject, t.client_id, c.display_name client_name, t.case_id, k.reference case_reference, t.status, false awaiting_reply, t.last_message_at, (select left(m.body, 160) from messages m where m.thread_id = t.id and m.direction <> 'INTERNO' and m.status in ('ENVIADO','RECIBIDO') order by m.created_at desc limit 1) last_body, 0 drafts from " + FROM
                + " where t.channel = 'PORTAL' and t.client_id = :c and exists (select 1 from messages m where m.thread_id = t.id and m.direction <> 'INTERNO' and m.status in ('ENVIADO','RECIBIDO')) order by t.last_message_at desc limit 100", "c", clientId);
    }

    public List<Map<String, Object>> clientMessages(UUID threadId, UUID clientId) {
        if (clientThreads(clientId).stream().noneMatch(t -> t.id.equals(threadId))) throw ApiException.notFound("Conversación");
        return db.maps("select m.id, m.direction, case when m.direction = 'ENTRANTE' then 'Usted' else a.full_name end author_name, m.body, m.sent_at from messages m left join users a on a.id = m.author_id where m.thread_id = :t and m.direction <> 'INTERNO' and m.status in ('ENVIADO','RECIBIDO') order by m.created_at", "t", threadId);
    }

    @Transactional
    public UUID fromClient(UUID threadId, UUID caseId, String subject, String body) {
        UUID client = Auth.user().clientId();
        UUID t = threadId;
        if (t == null) {
            if (caseId != null && db.count("select count(*) from cases where id = :k and client_id = :c and portal_visible and deleted_at is null", "k", caseId, "c", client) == 0) throw ApiException.notFound("Expediente");
            t = db.insert("insert into communication_threads (channel, subject, client_id, case_id, created_by) values ('PORTAL', :s, :c, :k, (select responsible_id from clients where id = :c))", "s", subject.trim(), "c", client, "k", caseId);
        } else {
            UUID known = t;
            if (clientThreads(client).stream().noneMatch(x -> x.id.equals(known))) throw ApiException.notFound("Conversación");
        }
        UUID id = db.insert("insert into messages (thread_id, direction, author_id, body, status, sent_at) values (:t, 'ENTRANTE', :me, :b, 'RECIBIDO', now())", "t", t, "me", Access.me(), "b", body.trim());
        db.run("update communication_threads set awaiting_reply = true, status = 'ABIERTO', last_message_at = now() where id = :t", "t", t);
        UUID to = db.maps("select coalesce(k.responsible_id, c.responsible_id, t.created_by) u from communication_threads t join clients c on c.id = t.client_id left join cases k on k.id = t.case_id where t.id = :t", "t", t).stream().map(m -> (UUID) m.get("u")).filter(java.util.Objects::nonNull).findFirst().orElse(null);
        notifications.send(to, "MENSAJE", "Mensaje de " + Auth.user().fullName(), body.length() > 120 ? body.substring(0, 120) + "…" : body, "/comunicaciones/" + t, "msg-" + id);
        incoming(t, id);
        return t;
    }
}
