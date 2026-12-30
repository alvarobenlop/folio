package es.folio;

import com.sun.net.httpserver.HttpServer;
import es.folio.common.Json;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;

/** Doble local de la API de Anthropic: registra lo que sale de la aplicación y responde lo que indique la prueba. */
final class FakeModel {
    static final List<String> RECEIVED = new ArrayList<>();
    private static final Deque<Map<String, Object>> NEXT = new ArrayDeque<>();
    private static final Deque<Failure> FAILURES = new ArrayDeque<>();
    private static HttpServer server;

    private record Failure(int status, String body, String retryAfter, long delay) {}

    private FakeModel() {}

    static synchronized String url() {
        if (server == null) {
            try {
                server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
            server.createContext("/", x -> {
                Map<String, Object> r;
                Failure f;
                synchronized (FakeModel.class) {
                    RECEIVED.add(new String(x.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
                    f = FAILURES.poll();
                }
                if (f != null) {
                    fail(x, f);
                    return;
                }
                synchronized (FakeModel.class) {
                    r = NEXT.isEmpty() ? message("end_turn", Map.of("type", "text", "text", "Sin respuesta preparada")) : NEXT.poll();
                }
                byte[] b = Json.write(r).getBytes(StandardCharsets.UTF_8);
                x.getResponseHeaders().add("Content-Type", "application/json");
                x.sendResponseHeaders(200, b.length);
                x.getResponseBody().write(b);
                x.close();
            });
            server.setExecutor(java.util.concurrent.Executors.newVirtualThreadPerTaskExecutor());
            server.start();
        }
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    static synchronized void reset() {
        RECEIVED.clear();
        NEXT.clear();
        FAILURES.clear();
    }

    static synchronized void text(String t) {
        NEXT.add(message("end_turn", Map.of("type", "text", "text", t)));
    }

    static synchronized void tool(String name, Map<String, Object> input) {
        NEXT.add(message("tool_use", Map.of("type", "tool_use", "id", "toolu_" + NEXT.size(), "name", name, "input", input)));
    }

    /** Respuesta literal, para los proveedores compatibles con OpenAI y la API de WhatsApp. */
    static synchronized void raw(Map<String, Object> body) {
        NEXT.add(body);
    }

    /** Antes que las respuestas preparadas: así se comprueba qué pasa cuando el servicio falla. */
    static synchronized void fail(int status, String body, String retryAfter, long delay) {
        FAILURES.add(new Failure(status, body, retryAfter, delay));
    }

    private static void fail(com.sun.net.httpserver.HttpExchange x, Failure f) throws IOException {
        try {
            Thread.sleep(f.delay);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        byte[] b = f.body.getBytes(StandardCharsets.UTF_8);
        x.getResponseHeaders().add("Content-Type", f.body.startsWith("<") ? "text/html" : "application/json");
        if (f.retryAfter != null) x.getResponseHeaders().add("Retry-After", f.retryAfter);
        try {
            x.sendResponseHeaders(f.status, b.length);
            x.getResponseBody().write(b);
        } catch (IOException e) {
            // Quien llamaba ya se había cansado de esperar.
        }
        x.close();
    }

    static synchronized void refusal() {
        NEXT.add(message("refusal", Map.of("type", "text", "text", "")));
    }

    private static Map<String, Object> message(String stop, Map<String, Object> block) {
        return Map.of("id", "msg_1", "type", "message", "role", "assistant", "model", "claude-opus-5-6", "stop_reason", stop, "content", List.of(block), "usage", Map.of("input_tokens", 100, "output_tokens", 20));
    }
}
