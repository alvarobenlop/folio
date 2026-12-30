package es.folio.ai;

import es.folio.common.FolioProperties;
import es.folio.common.Json;
import java.net.http.HttpClient;
import java.net.http.HttpConnectTimeoutException;
import java.time.Duration;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.databind.JsonNode;

/** Llamadas al servicio compatible con OpenAI: tiempos límite y reintentos acotados. Una respuesta lenta no se repite, porque puede haberse cobrado. */
@Component
class OpenAiClient {
    private static final int RETRIES = 2;
    private static final long MAX_WAIT = 5;
    private final String key;
    private final RestClient http;

    OpenAiClient(FolioProperties props) {
        key = props.ai().openaiKey();
        JdkClientHttpRequestFactory f = new JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build());
        f.setReadTimeout(Duration.ofSeconds(props.ai().timeoutSeconds()));
        http = RestClient.builder().requestFactory(f).baseUrl(props.ai().openaiBaseUrl()).build();
    }

    JsonNode post(String path, Object body) {
        String json = Json.write(body);
        for (int attempt = 0; ; attempt++) {
            long wait;
            try {
                JsonNode r = http.post().uri(path).header("Authorization", "Bearer " + key).contentType(MediaType.APPLICATION_JSON).body(json).retrieve().body(JsonNode.class);
                if (r == null) throw new RestClientException("respuesta vacía");
                return r;
            } catch (HttpClientErrorException.TooManyRequests e) {
                wait = retryAfter(e) * 1000;
                if (attempt == RETRIES || wait > MAX_WAIT * 1000) throw e;
            } catch (HttpServerErrorException e) {
                if (attempt == RETRIES) throw e;
                wait = 300L << attempt;
            } catch (ResourceAccessException e) {
                if (attempt == RETRIES || !(e.getCause() instanceof java.net.ConnectException || e.getCause() instanceof HttpConnectTimeoutException)) throw e;
                wait = 300L << attempt;
            }
            try {
                Thread.sleep(wait);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new RestClientException("interrumpido", e);
            }
        }
    }

    /** Sin cabecera legible se entiende que hay que esperar mucho: no se insiste. */
    private static long retryAfter(HttpClientErrorException e) {
        String h = e.getResponseHeaders() == null ? null : e.getResponseHeaders().getFirst("Retry-After");
        return h != null && h.matches("\\d{1,6}") ? Long.parseLong(h) : MAX_WAIT + 1;
    }
}
