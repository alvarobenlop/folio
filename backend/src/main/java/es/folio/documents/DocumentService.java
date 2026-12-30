package es.folio.documents;

import es.folio.audit.Audit;
import es.folio.automation.DomainEvent;
import es.folio.common.ApiException;
import es.folio.common.Crypto;
import es.folio.common.Db;
import es.folio.common.Page;
import es.folio.security.Access;
import es.folio.security.Auth;
import es.folio.security.CurrentUser;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class DocumentService {
    public static final String CATEGORIES = "CONTRATO|DEMANDA|CONTESTACION|SENTENCIA|NOTIFICACION|PODER|DOC_CLIENTE|FACTURA|PRESUPUESTO|ESCRITO|PRUEBA|OTRO";
    private static final int LINK_SECONDS = 300;
    private final Db db;
    private final Access access;
    private final Audit audit;
    private final Storage storage;
    private final VirusScanner scanner;
    private final Crypto crypto;
    private final ApplicationEventPublisher events;

    public record Meta(@NotBlank(message = "Indique el nombre") @Size(max = 200) String name, @NotBlank(message = "Elija la categoría") @Pattern(regexp = CATEGORIES, message = "Categoría no válida") String category, List<String> tags,
                       @Pattern(regexp = "INTERNO|COMPARTIDO|RESTRINGIDO") String visibility, UUID clientId, UUID caseId, List<UUID> allowedUserIds, Integer version) {}
    public record Row(UUID id, String name, String category, List<String> tags, String visibility, String status, String source, UUID clientId, String clientName, UUID caseId, String caseReference, int currentVersion, String mime, long sizeBytes, String textStatus,
                      Instant createdAt, String createdByName, String snippet) {}
    public record Version(UUID id, int versionNo, String fileName, String mime, long sizeBytes, String scanStatus, String textStatus, String textMethod, Integer pageCount, BigDecimal ocrConfidence, String textError, Instant textValidatedAt, Instant createdAt, String createdByName) {}
    public record Head(UUID id, String name, String category, List<String> tags, String visibility, String status, String source, UUID clientId, String clientName, UUID caseId, String caseReference, String caseTitle, int currentVersion, int version, Instant sharedAt, Instant createdAt, String createdByName) {}
    public record PageText(int page, String text) {}
    /** Evento interno: hay una versión nueva cuyo texto debe extraerse. */
    public record Uploaded(UUID orgId, UUID versionId) {}
    public record Content(String fileName, String mime, byte[] data, boolean inline) {}
    record Stored(UUID id, UUID documentId, String storageKey, String fileName, String mime) {}

    private static final Map<String, String> SORT = Map.of("name", "d.name", "createdAt", "d.created_at", "category", "d.category", "sizeBytes", "v.size_bytes");

    @Transactional(readOnly = true)
    public Page<Row> list(String q, UUID clientId, UUID caseId, String category, String visibility, String status, String tag, String sort, int page, int size) {
        boolean text = q != null && !q.isBlank();
        String snippet = text ? "(select ts_headline('public.es_unaccent', ch.content, websearch_to_tsquery('public.es_unaccent', :fts), 'MaxFragments=1, MaxWords=18, MinWords=8, StartSel=«, StopSel=»') from document_chunks ch where ch.document_id = d.id and ch.tsv @@ websearch_to_tsquery('public.es_unaccent', :fts) limit 1)" : "null::text";
        var query = db.query("d.id, d.name, d.category, d.tags, d.visibility, d.status, d.source, d.client_id, c.display_name client_name, d.case_id, k.reference case_reference, d.current_version, v.mime, v.size_bytes, v.text_status, d.created_at, u.full_name created_by_name, " + snippet + " snippet",
                        "documents d join document_versions v on v.document_id = d.id and v.version_no = d.current_version left join clients c on c.id = d.client_id left join cases k on k.id = d.case_id left join users u on u.id = d.created_by")
                .where("d.deleted_at is null").where(Access.documentScope("d"), "me", Access.me());
        if (text) query.where("(d.search like '%' || f_norm(:raw) || '%' or exists (select 1 from document_chunks ch where ch.document_id = d.id and ch.tsv @@ websearch_to_tsquery('public.es_unaccent', :fts)))", "raw", q.trim().replace("%", "\\%").replace("_", "\\_"), "fts", q);
        return query.eq("(d.client_id = :cl or k.client_id = :cl)", "cl", clientId).eq("d.case_id = :ca", "ca", caseId).eq("d.category = :cat", "cat", category).eq("d.visibility = :vis", "vis", visibility)
                .where("d.status = :st", "st", status == null || status.isBlank() ? "ACTIVO" : status).eq(":tag = any(d.tags)", "tag", tag).order(sort, SORT, "d.created_at desc, d.id").page(Row.class, page, size);
    }

    @Transactional(readOnly = true)
    public Head head(UUID id) {
        access.requireDocument(id);
        return db.one(Head.class, "select d.id, d.name, d.category, d.tags, d.visibility, d.status, d.source, d.client_id, c.display_name client_name, d.case_id, k.reference case_reference, k.title case_title, d.current_version, d.version, d.shared_at, d.created_at, u.full_name created_by_name from documents d left join clients c on c.id = d.client_id left join cases k on k.id = d.case_id left join users u on u.id = d.created_by where d.id = :id", "id", id).orElseThrow();
    }

    public List<Version> versions(UUID id) {
        return db.list(Version.class, "select v.id, v.version_no, v.file_name, v.mime, v.size_bytes, v.scan_status, v.text_status, v.text_method, v.page_count, v.ocr_confidence, v.text_error, v.text_validated_at, v.created_at, u.full_name created_by_name from document_versions v left join users u on u.id = v.created_by where v.document_id = :id order by v.version_no desc", "id", id);
    }

    public List<UUID> allowed(UUID id) {
        return db.list(UUID.class, "select user_id from document_permissions where document_id = :id", "id", id);
    }

    // ---------- Alta y versiones ----------
    @Transactional
    public UUID upload(Meta m, String fileName, byte[] content, String source) {
        Auth.require("documents.write");
        if ("COMPARTIDO".equals(m.visibility)) Auth.require("documents.share");
        UUID clientId = m.clientId;
        if (m.caseId != null) {
            access.requireCase(m.caseId);
            clientId = db.one(UUID.class, "select client_id from cases where id = :c", "c", m.caseId).orElseThrow();
        } else if (clientId != null) access.requireClient(clientId);
        return store(m, clientId, fileName, content, source);
    }

    /** Sin comprobación de rol: lo usan el portal y los procesos que ya la han hecho. */
    @Transactional
    public UUID store(Meta m, UUID clientId, String fileName, byte[] content, String source) {
        String safe = FileTypes.safeName(fileName);
        Checked c = check(safe, content);
        boolean shared = "COMPARTIDO".equals(m.visibility);
        UUID id = db.insert("insert into documents (client_id, case_id, name, category, tags, visibility, source, created_by, shared_at, shared_by) values (:cl, :ca, :n, :cat, :t::text[], coalesce(:v, 'INTERNO'), :s, :me, case when :sh then now() end, case when :sh then :me::uuid end)",
                "cl", clientId, "ca", m.caseId, "n", m.name == null || m.name.isBlank() ? safe : m.name.trim(), "cat", m.category == null ? "OTRO" : m.category, "t", Db.array(tags(m.tags)), "v", m.visibility, "s", source, "me", Access.me(), "sh", shared);
        addVersion(id, 1, safe, c, content);
        setAllowed(id, m);
        audit.log("SUBIR", "DOCUMENTO", id, "Documento " + safe + (shared ? " (compartido con el cliente)" : ""));
        return id;
    }

    @Transactional
    public void addVersion(UUID id, String fileName, byte[] content) {
        Auth.require("documents.write");
        Head h = head(id);
        String safe = FileTypes.safeName(fileName);
        Checked c = check(safe, content);
        // El bloqueo de fila ordena dos subidas simultáneas.
        int next = db.one(Integer.class, "update documents set current_version = current_version + 1, version = version + 1, updated_at = now() where id = :id returning current_version", "id", id).orElseThrow();
        addVersion(id, next, safe, c, content);
        audit.log("NUEVA_VERSION", "DOCUMENTO", id, h.name + ": versión " + next);
    }

    private record Checked(String mime, String scan) {}

    private Checked check(String name, byte[] content) {
        int max = db.one(Integer.class, "select document_max_mb from organizations where id = :o", "o", Auth.user().orgId()).orElse(50);
        if (content.length > max * 1024L * 1024L) throw ApiException.field("file", "El archivo supera el límite de " + max + " MB");
        return new Checked(FileTypes.verify(name, content), scanner.scan(content));
    }

    private void addVersion(UUID id, int no, String name, Checked c, byte[] content) {
        UUID org = Auth.user().orgId();
        String key = org + "/" + UUID.randomUUID();
        storage.put(key, content);
        cleanupOnRollback(key);
        UUID v = db.insert("insert into document_versions (document_id, version_no, storage_key, file_name, mime, size_bytes, sha256, scan_status, created_by) values (:d, :n, :k, :f, :m, :s, :h, :sc, :me)",
                "d", id, "n", no, "k", key, "f", name, "m", c.mime, "s", content.length, "h", Crypto.sha256(content), "sc", c.scan, "me", Access.me());
        events.publishEvent(new Uploaded(org, v));
    }

    private void cleanupOnRollback(String key) {
        org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(new org.springframework.transaction.support.TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status != STATUS_COMMITTED) storage.delete(key);
            }
        });
    }

    private static List<String> tags(List<String> t) {
        return t == null ? List.of() : t.stream().map(String::trim).filter(s -> !s.isEmpty()).map(s -> s.length() > 40 ? s.substring(0, 40) : s).distinct().limit(20).toList();
    }

    private void setAllowed(UUID id, Meta m) {
        db.run("delete from document_permissions where document_id = :d", "d", id);
        if (!"RESTRINGIDO".equals(m.visibility) || m.allowedUserIds == null) return;
        for (UUID u : m.allowedUserIds.stream().distinct().toList()) {
            access.requireStaff(u, "allowedUserIds");
            db.run("insert into document_permissions (document_id, user_id) values (:d, :u)", "d", id, "u", u);
        }
    }

    // ---------- Modificación ----------
    @Transactional
    public void update(UUID id, Meta m) {
        Auth.require("documents.write");
        Head h = head(id);
        boolean share = "COMPARTIDO".equals(m.visibility);
        if (share != "COMPARTIDO".equals(h.visibility)) Auth.require("documents.share");
        UUID clientId = m.clientId;
        if (m.caseId != null) {
            access.requireCase(m.caseId);
            clientId = db.one(UUID.class, "select client_id from cases where id = :c", "c", m.caseId).orElseThrow();
        } else if (clientId != null) access.requireClient(clientId);
        // Cambiar de destinatario un documento compartido lo mostraría a otra persona.
        if (share && h.sharedAt != null && !java.util.Objects.equals(clientId, h.clientId)) throw ApiException.invalid("Deje de compartir el documento antes de moverlo a otro cliente");
        if (share && clientId == null) throw ApiException.field("visibility", "Para compartirlo debe pertenecer a un cliente o expediente");
        int n = db.run("update documents set name = :n, category = :c, tags = :t::text[], visibility = coalesce(:v, visibility), client_id = :cl, case_id = :ca, version = version + 1, updated_at = now(), shared_at = case when :sh then coalesce(shared_at, now()) end, shared_by = case when :sh then coalesce(shared_by, :me) end where id = :id and version = coalesce(:ver, version)",
                "n", m.name.trim(), "c", m.category, "t", Db.array(tags(m.tags)), "v", m.visibility, "cl", clientId, "ca", m.caseId, "sh", share, "me", Access.me(), "id", id, "ver", m.version);
        if (n == 0) throw new OptimisticLockingFailureException("documento");
        setAllowed(id, m);
        Map<String, Object> ch = new LinkedHashMap<>();
        if (!h.name.equals(m.name.trim())) ch.put("nombre", Map.of("antes", h.name, "despues", m.name.trim()));
        if (!h.category.equals(m.category)) ch.put("categoria", Map.of("antes", h.category, "despues", m.category));
        if (m.visibility != null && !h.visibility.equals(m.visibility)) ch.put("visibilidad", Map.of("antes", h.visibility, "despues", m.visibility));
        audit.log("MODIFICAR", "DOCUMENTO", id, "Documento " + m.name, ch);
        if (share && !"COMPARTIDO".equals(h.visibility)) shared(id, m.name, clientId);
    }

    @Transactional
    public void share(UUID id, boolean on) {
        Auth.require("documents.share");
        Head h = head(id);
        if (on && h.clientId == null) throw ApiException.invalid("Para compartirlo debe pertenecer a un cliente o expediente");
        if (on && h.caseId != null && db.count("select count(*) from cases where id = :c and portal_visible", "c", h.caseId) == 0) throw ApiException.invalid("El expediente no está visible en el portal. Actívelo antes de compartir documentos");
        if (on == "COMPARTIDO".equals(h.visibility)) return;
        db.run("update documents set visibility = :v, shared_at = case when :on then now() end, shared_by = case when :on then :me::uuid end, version = version + 1, updated_at = now() where id = :id", "v", on ? "COMPARTIDO" : "INTERNO", "on", on, "me", Access.me(), "id", id);
        audit.log(on ? "COMPARTIR" : "DEJAR_DE_COMPARTIR", "DOCUMENTO", id, h.name + (on ? " compartido con " : " ya no se comparte con ") + h.clientName);
        if (on) shared(id, h.name, h.clientId);
    }

    private void shared(UUID id, String name, UUID clientId) {
        events.publishEvent(new DomainEvent("DOCUMENTO_COMPARTIDO", id, Map.of("name", name, "clientId", clientId), Instant.now().toString()));
    }

    @Transactional
    public void archive(UUID id, boolean archived) {
        Auth.require("documents.write");
        Head h = head(id);
        db.run("update documents set status = :s, version = version + 1, updated_at = now() where id = :id", "s", archived ? "ARCHIVADO" : "ACTIVO", "id", id);
        audit.log(archived ? "ARCHIVAR" : "RECUPERAR", "DOCUMENTO", id, h.name);
    }

    @Transactional
    public void delete(UUID id) {
        Auth.require("documents.delete");
        Head h = head(id);
        db.run("update documents set deleted_at = now(), deleted_by = :me, visibility = case when visibility = 'COMPARTIDO' then 'INTERNO' else visibility end, shared_at = null where id = :id", "me", Access.me(), "id", id);
        audit.log("ELIMINAR", "DOCUMENTO", id, h.name + " enviado a la papelera");
    }

    // ---------- Texto ----------
    @Transactional(readOnly = true)
    public List<PageText> text(UUID id) {
        access.requireDocument(id);
        return db.list(PageText.class, "select ch.page, string_agg(ch.content, E'\\n' order by ch.ordinal) as text from document_chunks ch join document_versions v on v.id = ch.version_id join documents d on d.id = v.document_id and d.current_version = v.version_no where d.id = :id group by ch.page order by ch.page", "id", id);
    }

    public String plainText(UUID id) {
        StringBuilder b = new StringBuilder();
        for (PageText p : text(id)) b.append("[Página ").append(p.page).append("]\n").append(p.text).append("\n\n");
        return b.toString();
    }

    // ---------- Descarga ----------
    /** Enlace firmado: caduca en cinco minutos y solo sirve a la persona que lo pidió. */
    @Transactional
    public String link(UUID id, Integer versionNo, boolean inline) {
        CurrentUser u = Auth.user();
        if (u.clientId() == null) access.requireDocument(id);
        else requireShared(id, u.clientId());
        Stored v = db.one(Stored.class, "select v.id, v.document_id, v.storage_key, v.file_name, v.mime from document_versions v join documents d on d.id = v.document_id where d.id = :id and v.version_no = coalesce(:n, d.current_version)", "id", id, "n", u.clientId() == null ? versionNo : null).orElseThrow(() -> ApiException.notFound("Versión"));
        String payload = v.id + "." + u.userId() + "." + (Instant.now().getEpochSecond() + LINK_SECONDS) + "." + (inline ? "i" : "a");
        audit.log(inline ? "VISUALIZAR" : "DESCARGAR", "DOCUMENTO", id, v.fileName);
        return "/api/files/" + payload + "." + crypto.sign(payload);
    }

    void requireShared(UUID id, UUID clientId) {
        if (db.count("select count(*) from documents d left join cases k on k.id = d.case_id where d.id = :id and d.client_id = :c and d.visibility = 'COMPARTIDO' and d.deleted_at is null and d.status = 'ACTIVO' and (d.case_id is null or k.portal_visible and k.deleted_at is null)", "id", id, "c", clientId) == 0) throw ApiException.notFound("Documento");
    }

    @Transactional(readOnly = true)
    public Content open(String token) {
        int cut = token.lastIndexOf('.');
        String[] p = cut < 0 ? new String[0] : token.substring(0, cut).split("\\.");
        if (p.length != 4 || !crypto.verify(token.substring(0, cut), token.substring(cut + 1))) throw ApiException.notFound("Enlace");
        CurrentUser u = Auth.user();
        if (!p[1].equals(u.userId().toString())) throw ApiException.notFound("Enlace");
        if (Long.parseLong(p[2]) < Instant.now().getEpochSecond()) throw new ApiException(org.springframework.http.HttpStatus.GONE, "ENLACE_CADUCADO", "El enlace ha caducado. Vuelva a abrir el documento", Map.of());
        Stored v = db.one(Stored.class, "select id, document_id, storage_key, file_name, mime from document_versions where id = :id", "id", UUID.fromString(p[0])).orElseThrow(() -> ApiException.notFound("Documento"));
        // El permiso se comprueba otra vez: puede haberse retirado desde que se emitió el enlace.
        if (u.clientId() == null) access.requireDocument(v.documentId);
        else requireShared(v.documentId, u.clientId());
        return new Content(v.fileName, v.mime, storage.get(v.storageKey), "i".equals(p[3]));
    }

    /** Contenido de la versión vigente, para exportaciones. Quien llama comprueba el acceso. */
    public Content current(UUID id) {
        Stored v = db.one(Stored.class, "select v.id, v.document_id, v.storage_key, v.file_name, v.mime from document_versions v join documents d on d.id = v.document_id and d.current_version = v.version_no where d.id = :id", "id", id).orElseThrow();
        return new Content(v.fileName, v.mime, storage.get(v.storageKey), false);
    }
}
