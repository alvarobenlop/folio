package es.folio.ai;

import es.folio.common.ApiException;
import es.folio.common.FolioProperties;
import es.folio.common.Json;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClientException;
import tools.jackson.databind.JsonNode;

/** OpenAI o cualquier servicio compatible con chat/completions (OPENAI_BASE_URL), también uno alojado por el despacho. */
@Slf4j
@Component
class OpenAiProvider implements AiProvider {
    private static final int MAX_STEPS = 8;
    private final FolioProperties.Ai cfg;
    /** Entre todos los pasos de una consulta. */
    private static final Duration TOTAL = Duration.ofMinutes(4);
    private final OpenAiClient http;

    OpenAiProvider(FolioProperties props, OpenAiClient http) {
        cfg = props.ai();
        this.http = http;
    }

    @Override
    public String name() {
        return "OPENAI";
    }

    @Override
    public String model() {
        return cfg.openaiModel();
    }

    @Override
    public boolean external() {
        // Un modelo servido en el propio equipo, por ejemplo con Ollama, no saca datos fuera.
        String host = java.net.URI.create(cfg.openaiBaseUrl()).getHost();
        return host == null || !(host.equals("localhost") || host.startsWith("127.") || host.equals("host.docker.internal"));
    }

    @Override
    public boolean available() {
        return cfg.openaiKey() != null && !cfg.openaiKey().isBlank() && cfg.openaiModel() != null && !cfg.openaiModel().isBlank();
    }

    @Override
    public Reply complete(Request r, BiFunction<String, Map<String, Object>, String> runTool) {
        List<Object> messages = new ArrayList<>();
        messages.add(Map.of("role", "system", "content", r.system()));
        r.history().forEach(t -> messages.add(Map.of("role", t.user() ? "user" : "assistant", "content", t.text())));
        messages.add(Map.of("role", "user", "content", r.message()));
        long end = System.nanoTime() + TOTAL.toNanos();
        int in = 0;
        int out = 0;
        try {
            for (int step = 0; step < MAX_STEPS; step++) {
                Map<String, Object> body = new LinkedHashMap<>(Map.of("model", cfg.openaiModel(), "messages", messages));
                if (!cfg.openaiReasoningEffort().isBlank()) body.put("reasoning_effort", cfg.openaiReasoningEffort());
                if (!r.tools().isEmpty()) body.put("tools", r.tools().stream().map(t -> Map.of("type", "function", "function", Map.of("name", t.name(), "description", t.description(), "parameters", t.schema()))).toList());
                if (System.nanoTime() > end) throw new RestClientException("tiempo agotado");
                JsonNode res = http.post("/chat/completions", body);
                in += res.path("usage").path("prompt_tokens").asInt(0);
                out += res.path("usage").path("completion_tokens").asInt(0);
                JsonNode choice = res.path("choices").path(0);
                JsonNode m = choice.path("message");
                if (!"tool_calls".equals(choice.path("finish_reason").asString(""))) return new Reply(m.path("content").asString("").strip(), in, out);
                messages.add(m);
                for (JsonNode c : m.path("tool_calls")) {
                    String content;
                    try {
                        content = runTool.apply(c.path("function").path("name").asString(), Json.map(Json.read(c.path("function").path("arguments").asString("{}"))));
                    } catch (ApiException e) {
                        content = "Error: " + e.getMessage();
                    } catch (tools.jackson.core.JacksonException e) {
                        content = "Error: argumentos no válidos";
                    }
                    messages.add(Map.of("role", "tool", "tool_call_id", c.path("id").asString(), "content", content));
                }
            }
        } catch (HttpClientErrorException.TooManyRequests e) {
            throw ApiException.tooMany("El proveedor de IA ha limitado las peticiones. Espere un momento");
        } catch (HttpClientErrorException.Unauthorized | HttpClientErrorException.Forbidden e) {
            log.error("El proveedor de IA rechaza la clave configurada");
            throw new ApiException(HttpStatus.BAD_GATEWAY, "IA_MAL_CONFIGURADA", "El proveedor de IA rechaza la clave del servidor. Avise a quien lo administra", Map.of());
        } catch (RestClientException e) {
            log.warn("Fallo del proveedor de IA: {}", e.getClass().getSimpleName());
            throw new ApiException(HttpStatus.BAD_GATEWAY, "IA_NO_DISPONIBLE", "El proveedor de IA no ha respondido. Inténtelo de nuevo en unos minutos", Map.of());
        }
        return new Reply("No he podido completar la consulta en el número máximo de pasos. Acótela un poco más.", in, out);
    }
}
