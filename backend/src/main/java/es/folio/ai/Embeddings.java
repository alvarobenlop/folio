package es.folio.ai;

import es.folio.common.FolioProperties;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClientException;
import tools.jackson.databind.JsonNode;

/**
 * Vectores para la búsqueda. Sin proveedor externo se usa un vector léxico local (palabras y trigramas
 * con hashing): tolera variantes y erratas, pero NO entiende sinónimos. La interfaz lo indica así.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class Embeddings {
    public static final String LOCAL = "lexico-local-256";
    private static final int DIM = 256;
    private final FolioProperties props;
    private final OpenAiClient http;

    /** Cada vector lleva el modelo que lo hizo: dos modelos distintos no se pueden comparar. */
    public record Vector(String model, float[] values) {}

    public boolean semantic() {
        return props.ai().openaiKey() != null && !props.ai().openaiKey().isBlank();
    }

    /** external: el despacho ha autorizado enviar este texto a un proveedor externo. Si el servicio falla, queda el vector léxico. */
    public List<Vector> embed(List<String> texts, boolean external) {
        if (external && semantic()) {
            try {
                List<Vector> out = new ArrayList<>();
                for (JsonNode d : http.post("/embeddings", Map.of("model", props.ai().openaiEmbeddingModel(), "input", texts, "dimensions", DIM)).path("data")) {
                    float[] v = new float[d.path("embedding").size()];
                    for (int i = 0; i < v.length; i++) v[i] = (float) d.path("embedding").get(i).asDouble();
                    if (v.length == DIM) out.add(new Vector(props.ai().openaiEmbeddingModel(), v));
                }
                if (out.size() == texts.size()) return out;
                log.warn("El servicio de vectores ha devuelto {} de {}. Se usan los léxicos", out.size(), texts.size());
            } catch (RestClientException e) {
                log.warn("Fallo del servicio de vectores: {}. Se usan los léxicos", e.getClass().getSimpleName());
            }
        }
        return texts.stream().map(t -> new Vector(LOCAL, lexical(t))).toList();
    }

    static float[] lexical(String text) {
        float[] v = new float[DIM];
        String n = Normalizer.normalize(text.toLowerCase(Locale.ROOT), Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        for (String w : n.split("[^\\p{L}\\p{N}]+")) {
            if (w.length() < 3) continue;
            add(v, w, 1f);
            String padded = "^" + w + "$";
            for (int i = 0; i + 3 <= padded.length(); i++) add(v, padded.substring(i, i + 3), 0.35f);
        }
        double norm = 0;
        for (float x : v) norm += x * x;
        if (norm > 0) for (int i = 0; i < DIM; i++) v[i] /= (float) Math.sqrt(norm);
        return v;
    }

    private static void add(float[] v, String token, float weight) {
        int h = token.hashCode() * 0x9E3779B9;
        v[(h >>> 8) % DIM] += (h & 1) == 0 ? weight : -weight;
    }

    public static double cosine(float[] a, float[] b) {
        if (a == null || b == null || a.length != b.length) return 0;
        double dot = 0;
        double na = 0;
        double nb = 0;
        for (int i = 0; i < a.length; i++) {
            dot += a[i] * b[i];
            na += a[i] * a[i];
            nb += b[i] * b[i];
        }
        return na == 0 || nb == 0 ? 0 : dot / Math.sqrt(na * nb);
    }
}
