package es.folio.ai;

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.anthropic.core.JsonValue;
import com.anthropic.errors.AnthropicException;
import com.anthropic.errors.RateLimitException;
import com.anthropic.models.beta.AnthropicBeta;
import com.anthropic.models.beta.messages.BetaContentBlock;
import com.anthropic.models.beta.messages.BetaContentBlockParam;
import com.anthropic.models.beta.messages.BetaMessage;
import com.anthropic.models.beta.messages.BetaMessageParam;
import com.anthropic.models.beta.messages.BetaOutputConfig;
import com.anthropic.models.beta.messages.BetaStopReason;
import com.anthropic.models.beta.messages.BetaTool;
import com.anthropic.models.beta.messages.BetaToolResultBlockParam;
import com.anthropic.models.beta.messages.BetaToolUseBlock;
import com.anthropic.models.beta.messages.MessageCreateParams;
import es.folio.common.ApiException;
import es.folio.common.FolioProperties;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Claude mediante el SDK oficial. Bucle de herramientas manual: cada llamada pasa por los controles del despacho. */
@Slf4j
@Component
class AnthropicProvider implements AiProvider {
    private static final int MAX_STEPS = 8;
    private static final long MAX_TOKENS = 16_000;
    private final FolioProperties.Ai cfg;
    private final String baseUrl;
    private volatile AnthropicClient client;

    AnthropicProvider(FolioProperties props, @Value("${ANTHROPIC_BASE_URL:}") String baseUrl) {
        this.cfg = props.ai();
        this.baseUrl = baseUrl;
    }

    @Override
    public String name() {
        return "ANTHROPIC";
    }

    @Override
    public String model() {
        return cfg.anthropicModel();
    }

    @Override
    public boolean external() {
        return true;
    }

    @Override
    public boolean available() {
        return cfg.anthropicKey() != null && !cfg.anthropicKey().isBlank();
    }

    private AnthropicClient client() {
        if (client == null) {
            var b = AnthropicOkHttpClient.builder().apiKey(cfg.anthropicKey()).timeout(Duration.ofSeconds(cfg.timeoutSeconds())).maxRetries(2);
            if (!baseUrl.isBlank()) b.baseUrl(baseUrl);
            client = b.build();
        }
        return client;
    }

    @Override
    public Reply complete(Request r, BiFunction<String, Map<String, Object>, String> runTool) {
        MessageCreateParams.Builder p = MessageCreateParams.builder().model(model()).maxTokens(MAX_TOKENS).system(r.system())
                .outputConfig(BetaOutputConfig.builder().effort(BetaOutputConfig.Effort.MEDIUM).build())
                // Si el clasificador de seguridad rechaza la petición, la API la reintenta en otro modelo de Anthropic.
                .fallbacksDefault().addBeta(AnthropicBeta.SERVER_SIDE_FALLBACK_2026_07_01);
        for (ToolSpec t : r.tools()) p.addTool(tool(t));
        for (Turn t : r.history()) {
            if (t.user()) p.addUserMessage(t.text());
            else p.addAssistantMessage(t.text());
        }
        p.addUserMessage(r.message());
        long in = 0;
        long out = 0;
        try {
            for (int step = 0; step < MAX_STEPS; step++) {
                BetaMessage m = client().beta().messages().create(p.build());
                in += m.usage().inputTokens();
                out += m.usage().outputTokens();
                BetaStopReason stop = m.stopReason().orElse(BetaStopReason.END_TURN);
                if (stop.equals(BetaStopReason.REFUSAL)) throw ApiException.invalid("El modelo ha declinado responder a esta petición");
                if (!stop.equals(BetaStopReason.TOOL_USE)) {
                    String text = m.content().stream().flatMap(b -> b.text().stream()).map(x -> x.text()).collect(Collectors.joining("\n")).strip();
                    if (stop.equals(BetaStopReason.MAX_TOKENS)) text += "\n\n[Respuesta cortada por longitud]";
                    return new Reply(text, (int) in, (int) out);
                }
                p.addMessage(m);
                List<BetaContentBlockParam> results = new ArrayList<>();
                for (BetaContentBlock b : m.content()) b.toolUse().ifPresent(use -> results.add(result(use, runTool)));
                p.addMessage(BetaMessageParam.ofUserOfContentBlockParams(results));
            }
        } catch (RateLimitException e) {
            throw ApiException.tooMany("El proveedor de IA ha limitado las peticiones. Espere un momento");
        } catch (AnthropicException e) {
            // Nunca se registra el contenido de la conversación.
            log.warn("Fallo del proveedor de IA: {}", e.getClass().getSimpleName());
            throw new ApiException(org.springframework.http.HttpStatus.BAD_GATEWAY, "IA_NO_DISPONIBLE", "El proveedor de IA no ha respondido. Inténtelo de nuevo en unos minutos", Map.of());
        }
        return new Reply("No he podido completar la consulta en el número máximo de pasos. Acótela un poco más.", (int) in, (int) out);
    }

    @SuppressWarnings("unchecked")
    private static BetaContentBlockParam result(BetaToolUseBlock use, BiFunction<String, Map<String, Object>, String> runTool) {
        String content;
        boolean error = false;
        try {
            content = runTool.apply(use.name(), use._input().convert(Map.class));
        } catch (ApiException e) {
            content = "Error: " + e.getMessage();
            error = true;
        }
        return BetaContentBlockParam.ofToolResult(BetaToolResultBlockParam.builder().toolUseId(use.id()).content(content).isError(error).build());
    }

    @SuppressWarnings("unchecked")
    private static BetaTool tool(ToolSpec t) {
        BetaTool.InputSchema.Properties.Builder props = BetaTool.InputSchema.Properties.builder();
        ((Map<String, Object>) t.schema().get("properties")).forEach((k, v) -> props.putAdditionalProperty(k, JsonValue.from(v)));
        return BetaTool.builder().name(t.name()).description(t.description()).inputSchema(BetaTool.InputSchema.builder().properties(props.build()).required((List<String>) t.schema().get("required")).build()).build();
    }
}
