package es.folio.ai;

import es.folio.common.Db;
import es.folio.security.Access;
import es.folio.security.Auth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Búsqueda híbrida (texto completo en español y vectores) sobre los documentos que la persona puede leer. */
@Component
@RequiredArgsConstructor
public class Retriever {
    private static final Set<String> STOP = Set.of("que", "los", "las", "del", "una", "uno", "por", "para", "con", "sin", "como", "cual", "cuales", "cuando", "donde", "quien", "este", "esta", "estos", "sobre", "hay", "dice", "tiene", "son", "fue", "sus", "mas", "documento", "documentos", "expediente", "dime", "busca", "buscar", "cuanto", "cuanta", "existe", "segun");
    private static final int K = 60;
    private final Db db;
    private final Embeddings embeddings;

    public record Passage(UUID documentId, String documentName, UUID caseId, String caseReference, int page, String text, double score) {}
    record Row(UUID id, UUID documentId, String documentName, UUID caseId, String caseReference, int page, String content, List<Number> embedding, String embeddingModel, double rank) {}
    record Policy(String aiProvider, boolean aiAnonymize) {}

    static List<String> words(String q) {
        return java.util.Arrays.stream(LegalReader.plain(q).split("[^a-z0-9ñ]+")).filter(w -> w.length() > 2 && !STOP.contains(w)).distinct().limit(12).toList();
    }

    public List<Passage> search(String query, UUID caseId, UUID documentId, int limit) {
        Auth.require("documents.read");
        List<String> words = words(query);
        if (words.isEmpty()) return List.of();
        String scope = Access.documentScope("d");
        // Primero, los documentos visibles; la relevancia se calcula solo sobre ellos. Al revés, cada pregunta puntuaba todos los del despacho.
        // Solo entran los filtros que se usan: con «:case is null or ...», PostgreSQL prepara a la décima consulta un plan que espera un único documento y tarda veinte veces más.
        String visible = "with visible as materialized (select d.id, d.name, d.case_id, d.created_at from documents d where d.deleted_at is null and d.status = 'ACTIVO'"
                + (caseId == null ? "" : " and d.case_id = :case") + (documentId == null ? "" : " and d.id = :doc") + " and " + scope + ")";
        String columns = " select ch.id, ch.document_id, d.name document_name, d.case_id, k.reference case_reference, ch.page, ch.content, ch.embedding, ch.embedding_model, ";
        Object[] p = {"q", String.join(" or ", words), "case", caseId, "doc", documentId, "me", Access.me()};
        List<Row> text = db.list(Row.class, visible + ", asked as materialized (select websearch_to_tsquery('public.es_unaccent', :q) as words)"
                + ", best as materialized (select ch.id, ts_rank_cd(ch.tsv, (select words from asked))::float8 as rank from document_chunks ch"
                + " where ch.document_id in (select id from visible) and ch.tsv @@ (select words from asked) order by rank desc limit 60)"
                + columns + "b.rank from best b join document_chunks ch on ch.id = b.id join visible d on d.id = ch.document_id left join cases k on k.id = d.case_id order by b.rank desc", p);
        // Vectores: exactos sobre el ámbito elegido; sin ámbito, sobre los candidatos del texto completo.
        List<Row> pool = caseId == null && documentId == null ? text : db.list(Row.class, visible + columns
                + "0::float8 as rank from visible d join document_chunks ch on ch.document_id = d.id left join cases k on k.id = d.case_id order by d.created_at desc, ch.ordinal limit 1500", p);
        Policy pol = db.one(Policy.class, "select ai_provider, ai_anonymize from organizations where id = :o", "o", Auth.user().orgId()).orElseThrow();
        boolean external = "OPENAI".equals(pol.aiProvider) && !pol.aiAnonymize && embeddings.semantic();
        // Un fragmento solo se compara con el vector de su mismo modelo: puede haberlos de antes y después de cambiar de proveedor.
        Embeddings.Vector v = external ? embeddings.embed(List.of(query), true).getFirst() : null;
        float[] lexical = Embeddings.lexical(query);
        Map<UUID, Double> cos = pool.stream().collect(Collectors.toMap(Row::id, r -> Embeddings.LOCAL.equals(r.embeddingModel) ? above(Embeddings.cosine(lexical, floats(r.embedding)), 0.12)
                : v != null && v.model().equals(r.embeddingModel) ? above(Embeddings.cosine(v.values(), floats(r.embedding)), 0.25) : 0, (a, b) -> a));
        List<Row> near = pool.stream().filter(r -> cos.get(r.id) > 0).sorted(Comparator.comparingDouble((Row r) -> cos.get(r.id)).reversed()).limit(60).toList();
        Map<UUID, Double> score = new HashMap<>();
        Map<UUID, Row> rows = new HashMap<>();
        for (List<Row> list : List.of(text, near)) {
            for (int i = 0; i < list.size(); i++) {
                rows.put(list.get(i).id, list.get(i));
                score.merge(list.get(i).id, 1.0 / (K + i), Double::sum);
            }
        }
        return score.entrySet().stream().sorted(Map.Entry.<UUID, Double>comparingByValue().reversed()).limit(limit).map(e -> {
            Row r = rows.get(e.getKey());
            return new Passage(r.documentId, r.documentName, r.caseId, r.caseReference, r.page, r.content, e.getValue());
        }).toList();
    }

    private static double above(double x, double min) {
        return x >= min ? x : 0;
    }

    private static float[] floats(List<Number> l) {
        if (l == null) return null;
        float[] f = new float[l.size()];
        for (int i = 0; i < f.length; i++) f[i] = l.get(i).floatValue();
        return f;
    }

    /** Frases literales con más coincidencias. Es lo que ofrece el modo local: citas, no redacción. */
    static List<String> sentences(String text, String query, int max) {
        List<String> words = words(query);
        List<String> parts = new ArrayList<>(new LinkedHashSet<>(java.util.Arrays.stream(text.replaceAll("\\s+", " ").split("(?<=[.;:?])\\s+(?=\\p{Lu}|\\d)")).filter(s -> s.length() > 15).toList()));
        return parts.stream().map(s -> Map.entry(s, hits(s, words))).filter(e -> e.getValue() > 0).sorted(Map.Entry.<String, Long>comparingByValue().reversed()).limit(max).map(Map.Entry::getKey).toList();
    }

    static long hits(String text, List<String> words) {
        List<String> tokens = List.of(LegalReader.plain(text).split("[^a-z0-9ñ/]+"));
        return words.stream().map(Retriever::stem).filter(w -> tokens.stream().anyMatch(t -> t.startsWith(w) && t.length() - w.length() <= (w.length() > 5 ? 5 : 3))).count();
    }

    /** Raíz aproximada: «pagos» encuentra «pago» y «pagar»; «contrato» no encuentra «contra». */
    private static String stem(String w) {
        String s = w.length() > 4 ? w.replaceAll("(?:es|s)$", "") : w;
        return s.length() > 3 ? s.replaceAll("[aeo]$", "") : s;
    }
}
