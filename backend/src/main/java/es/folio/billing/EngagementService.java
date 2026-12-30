package es.folio.billing;

import es.folio.agenda.Notifications;
import es.folio.audit.Audit;
import es.folio.common.ApiException;
import es.folio.common.Crypto;
import es.folio.common.Db;
import es.folio.common.Json;
import es.folio.documents.Exporter;
import es.folio.documents.Templates;
import es.folio.security.Access;
import es.folio.security.Auth;
import es.folio.security.CurrentUser;
import es.folio.tenant.TenantContext;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;

/** Hojas de encargo y su firma mediante un proveedor intercambiable. */
@Service
@RequiredArgsConstructor
public class EngagementService {
    private final Db db;
    private final Audit audit;
    private final Templates templates;
    private final Notifications notifications;
    private final SignatureProvider signatures;
    private final org.springframework.context.ApplicationEventPublisher events;

    public record Letter(UUID id, UUID budgetId, String budgetNumber, UUID clientId, String clientName, UUID caseId, String caseReference, String title, String body, String status, String signatureMode, String signerName, Instant signedAt, JsonNode evidence, Instant createdAt) {}
    record Source(UUID id, String number, UUID clientId, UUID caseId, String title, String description, String paymentTerms, String conditions, BigDecimal total) {}
    record LineRow(String description, BigDecimal base) {}

    private static final String SELECT = "select l.*, b.number budget_number, c.display_name client_name, k.reference case_reference from engagement_letters l left join budgets b on b.id = l.budget_id join clients c on c.id = l.client_id left join cases k on k.id = l.case_id where ";

    /** Contrato que debe cumplir un proveedor de firma cualificada. Hoy solo hay una implementación de demostración. */
    public interface SignatureProvider {
        String mode();

        Map<String, Object> sign(String signer, String document, String ip);
    }

    @Component
    static class DemoSignature implements SignatureProvider {
        @Override
        public String mode() {
            return "DEMO";
        }

        @Override
        public Map<String, Object> sign(String signer, String document, String ip) {
            Map<String, Object> e = new LinkedHashMap<>();
            e.put("aviso", "Firma simulada para demostración. No es una firma electrónica con validez jurídica.");
            e.put("firmante", signer);
            e.put("fecha", Instant.now().toString());
            e.put("ip", ip);
            e.put("huellaDocumento", Crypto.sha256(document));
            return e;
        }
    }

    public List<Letter> list(UUID caseId) {
        Auth.require("billing.read");
        return db.list(Letter.class, SELECT + Access.optionalCaseScope("l", "created_by") + " and (:c::uuid is null or l.case_id = :c) order by l.created_at desc limit 300", "me", Access.me(), "c", caseId);
    }

    public Letter get(UUID id) {
        Auth.require("billing.read");
        return db.one(Letter.class, SELECT + "l.id = :id and " + Access.optionalCaseScope("l", "created_by"), "id", id, "me", Access.me()).orElseThrow(() -> ApiException.notFound("Hoja de encargo"));
    }

    /** Sin sesión: también la usa la automatización. La restricción única evita duplicarla. */
    @Transactional
    public UUID fromBudget(UUID budgetId, UUID author) {
        var existing = db.one(UUID.class, "select id from engagement_letters where budget_id = :b", "b", budgetId);
        if (existing.isPresent()) return existing.get();
        Source b = db.one(Source.class, "select id, number, client_id, case_id, title, description, payment_terms, conditions, total from budgets where id = :b and deleted_at is null", "b", budgetId).orElseThrow(() -> ApiException.notFound("Presupuesto"));
        Map<String, String> v = templates.variables(TenantContext.get().orgId(), b.clientId, b.caseId, null);
        v.put("encargo.objeto", b.title + (b.description == null ? "" : "\n" + b.description));
        v.put("encargo.conceptos", String.join("\n", db.list(LineRow.class, "select description, base from budget_lines where budget_id = :b order by position", "b", budgetId).stream().map(l -> "- " + l.description + ": " + Money.eur(l.base)).toList()));
        v.put("encargo.total", Money.eur(b.total) + " (impuestos según presupuesto " + b.number + ")");
        v.put("encargo.pago", b.paymentTerms);
        v.put("encargo.condiciones", b.conditions);
        UUID id = db.insert("insert into engagement_letters (budget_id, client_id, case_id, title, body, created_by) values (:b, :c, :k, :t, :body, :u)", "b", budgetId, "c", b.clientId, "k", b.caseId, "t", "Hoja de encargo: " + b.title, "body", Templates.fill(templates.body("HOJA_ENCARGO"), v), "u", author);
        audit.log("CREAR", "HOJA_ENCARGO", id, "Hoja de encargo del presupuesto " + b.number);
        return id;
    }

    @Transactional
    public void edit(UUID id, String title, String body) {
        Auth.require("billing.write");
        if (!"BORRADOR".equals(get(id).status)) throw ApiException.conflict("Solo se puede editar en borrador");
        db.run("update engagement_letters set title = :t, body = :b where id = :id", "t", title.trim(), "b", body, "id", id);
        audit.log("MODIFICAR", "HOJA_ENCARGO", id, title);
    }

    @Transactional
    public void send(UUID id) {
        Auth.require("billing.write");
        Letter l = get(id);
        if (!"BORRADOR".equals(l.status)) throw ApiException.conflict("Ya se envió a firma");
        if (l.body.contains("[PENDIENTE")) throw ApiException.invalid("Complete los datos marcados como [PENDIENTE] antes de enviarla a firma");
        db.run("update engagement_letters set status = 'PENDIENTE_FIRMA', signature_mode = :m where id = :id", "m", signatures.mode(), "id", id);
        audit.log("ENVIAR_FIRMA", "HOJA_ENCARGO", id, l.title);
        events.publishEvent(new es.folio.automation.PortalNews(l.clientId, "FIRMA", "Documento pendiente de firma: " + l.title, "/portal/economia", "encargo-" + id));
    }

    /** La firma el cliente desde el portal. */
    @Transactional
    public void sign(UUID id, String signer, boolean accept) {
        CurrentUser u = Auth.user();
        Letter l = db.one(Letter.class, SELECT + "l.id = :id and l.client_id = :c", "id", id, "c", u.clientId()).orElseThrow(() -> ApiException.notFound("Documento"));
        int n = accept
                ? db.run("update engagement_letters set status = 'FIRMADA', signer_name = :s, signed_at = now(), evidence = :e::jsonb where id = :id and status = 'PENDIENTE_FIRMA'", "s", signer.trim(), "e", Json.write(signatures.sign(signer.trim(), l.body, u.ip())), "id", id)
                : db.run("update engagement_letters set status = 'RECHAZADA', signer_name = :s where id = :id and status = 'PENDIENTE_FIRMA'", "s", signer.trim(), "id", id);
        if (n == 0) throw ApiException.conflict("Este documento ya no está pendiente de firma");
        audit.log(accept ? "FIRMAR" : "RECHAZAR", "HOJA_ENCARGO", id, l.title + (accept ? " firmada (firma simulada) por " : " rechazada por ") + signer);
        UUID to = db.maps("select coalesce((select responsible_id from cases where id = :k), :u) u", "k", l.caseId, "u", db.one(UUID.class, "select created_by from engagement_letters where id = :id", "id", id).orElse(null)).stream().map(m -> (UUID) m.get("u")).filter(java.util.Objects::nonNull).findFirst().orElse(null);
        notifications.send(to, "FIRMA", (accept ? "Encargo firmado: " : "Encargo rechazado: ") + l.title, l.clientName, "/facturacion/encargos?abrir=" + id, "firma-" + id);
    }

    public Exporter.Doc document(Letter l) {
        List<String> notes = l.signedAt == null ? List.of() : List.of("Firmado por " + l.signerName + " el " + l.signedAt.atZone(java.time.ZoneId.systemDefault()).format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")) + ".",
                "Firma simulada para demostración. No es una firma electrónica con validez jurídica.", "Huella SHA-256 del texto: " + l.evidence.path("huellaDocumento").asString());
        return new Exporter.Doc(l.title, templates.lines(templates.letterhead(Auth.user().orgId())), List.of(l.clientName), List.of(), List.of(l.body.split("\\R", -1)), List.of(), List.of(), notes);
    }
}
