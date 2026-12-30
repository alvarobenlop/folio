package es.folio.documents;

import es.folio.ai.Embeddings;
import es.folio.common.Db;
import es.folio.common.FolioProperties;
import es.folio.tenant.TenantRunner;
import jakarta.annotation.PreDestroy;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/** Extracción de texto y fragmentación en segundo plano. La cola es la propia tabla: sobrevive a reinicios. */
@Slf4j
@Component
@RequiredArgsConstructor
public class DocumentProcessor {
    static final int CHUNK = 900;
    private final Db db;
    private final TenantRunner tenants;
    private final Storage storage;
    private final TextExtractor extractor;
    private final Embeddings embeddings;
    private final FolioProperties props;
    private final ExecutorService pool = Executors.newFixedThreadPool(2, r -> Thread.ofPlatform().daemon().name("documentos-", 0).unstarted(r));

    record Job(UUID id, UUID orgId, UUID documentId, String storageKey, String mime) {}
    record AiPolicy(String aiProvider, boolean aiAnonymize) {}
    record Chunk(int page, String text) {}

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    void uploaded(DocumentService.Uploaded e) {
        pool.submit(() -> process(e.orgId(), e.versionId()));
    }

    /** Red de seguridad: retoma lo que quedó a medias tras un reinicio. */
    @Scheduled(fixedDelay = 60_000, initialDelay = 20_000)
    void resume() {
        if (!props.schedulerEnabled()) return;
        tenants.asSystem(() -> db.run("update document_versions set text_status = 'PENDIENTE' where text_status = 'PROCESANDO' and created_at < now() - interval '30 minutes'"));
        List<Job> jobs = tenants.asSystem(() -> db.list(Job.class, "select id, org_id, document_id, storage_key, mime from document_versions where text_status = 'PENDIENTE' and created_at < now() - interval '1 minute' order by created_at limit 20"));
        jobs.forEach(j -> pool.submit(() -> process(j.orgId, j.id)));
    }

    public void process(UUID org, UUID versionId) {
        Job job = tenants.inOrg(org, null, () -> db.one(Job.class, "update document_versions set text_status = 'PROCESANDO' where id = :id and text_status = 'PENDIENTE' returning id, org_id, document_id, storage_key, mime", "id", versionId)).orElse(null);
        if (job == null) return;
        try {
            TextExtractor.Extraction e = extractor.extract(job.mime, storage.get(job.storageKey));
            List<Chunk> chunks = chunk(e.pages());
            List<Embeddings.Vector> vectors = vectors(org, chunks);
            tenants.runInOrg(org, null, () -> save(job, e, chunks, vectors));
        } catch (Exception | LinkageError ex) {
            log.warn("No se pudo leer la versión {}: {}", versionId, ex.toString());
            tenants.runInOrg(org, null, () -> db.run("update document_versions set text_status = 'ERROR', text_error = 'No se pudo leer el contenido del archivo' where id = :id", "id", versionId));
        }
    }

    private List<Embeddings.Vector> vectors(UUID org, List<Chunk> chunks) {
        AiPolicy p = tenants.inOrg(org, null, () -> db.one(AiPolicy.class, "select ai_provider, ai_anonymize from organizations where id = :o", "o", org)).orElseThrow();
        // El texto solo sale del servidor si el despacho eligió ese proveedor y desactivó la anonimización.
        boolean external = "OPENAI".equals(p.aiProvider) && !p.aiAnonymize && embeddings.semantic();
        List<Embeddings.Vector> out = new ArrayList<>();
        for (int i = 0; i < chunks.size(); i += 64) out.addAll(embeddings.embed(chunks.subList(i, Math.min(i + 64, chunks.size())).stream().map(Chunk::text).toList(), external));
        return out;
    }

    private void save(Job job, TextExtractor.Extraction e, List<Chunk> chunks, List<Embeddings.Vector> vectors) {
        // Solo se busca en la versión vigente: los fragmentos anteriores se sustituyen.
        db.run("delete from document_chunks where document_id = :d", "d", job.documentId);
        for (int i = 0; i < chunks.size(); i++) {
            Embeddings.Vector v = vectors.get(i);
            db.run("insert into document_chunks (document_id, version_id, page, ordinal, content, embedding, embedding_model) values (:d, :v, :p, :o, :c, :e::real[], :m)",
                    "d", job.documentId, "v", job.id, "p", chunks.get(i).page, "o", i, "c", chunks.get(i).text, "e", java.util.Arrays.toString(v.values()).replace('[', '{').replace(']', '}'), "m", v.model());
        }
        db.run("update document_versions set text_status = :s, text_method = :m, page_count = :p, ocr_confidence = :c, text_error = :w where id = :id",
                "s", e.empty() ? "SIN_TEXTO" : "COMPLETADO", "m", e.method(), "p", e.pages().isEmpty() ? null : e.pages().size(), "c", e.confidence(), "w", e.warning(), "id", job.id);
    }

    /** Fragmentos de tamaño acotado que respetan los párrafos y nunca mezclan páginas, para poder citar. */
    static List<Chunk> chunk(List<String> pages) {
        List<Chunk> out = new ArrayList<>();
        for (int p = 0; p < pages.size(); p++) {
            StringBuilder b = new StringBuilder();
            for (String para : pages.get(p).replace("\u0000", "").split("\\R")) {
                for (String part : split(para)) {
                    if (b.length() + part.length() > CHUNK && !b.isEmpty()) {
                        out.add(new Chunk(p + 1, b.toString().strip()));
                        b.setLength(0);
                    }
                    b.append(part).append('\n');
                }
            }
            if (!b.toString().isBlank()) out.add(new Chunk(p + 1, b.toString().strip()));
        }
        return out;
    }

    private static final Pattern SENTENCE = Pattern.compile("(?s).{1," + CHUNK + "}(?:(?<=[.;:])\\s+|$)|.{1," + CHUNK + "}");

    private static List<String> split(String para) {
        if (para.length() <= CHUNK) return List.of(para);
        List<String> out = new ArrayList<>();
        Matcher m = SENTENCE.matcher(para);
        while (m.find()) out.add(m.group().strip());
        return out;
    }

    @PreDestroy
    void stop() {
        pool.shutdown();
    }
}
