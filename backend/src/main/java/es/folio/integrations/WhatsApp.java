package es.folio.integrations;

import es.folio.common.ApiException;
import es.folio.common.Crypto;
import es.folio.common.Db;
import es.folio.common.Json;
import es.folio.tenant.TenantRunner;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.HexFormat;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.databind.JsonNode;

/** API oficial de WhatsApp Business (Cloud API). Sin credenciales del despacho no envía nada. */
@Component
public class WhatsApp {
    private final Db db;
    private final Crypto crypto;
    private final RestClient http;

    WhatsApp(Db db, Crypto crypto, @Value("${WHATSAPP_API_URL:https://graph.facebook.com}") String url) {
        this.db = db;
        this.crypto = crypto;
        JdkClientHttpRequestFactory f = new JdkClientHttpRequestFactory();
        f.setReadTimeout(Duration.ofSeconds(20));
        http = RestClient.builder().requestFactory(f).baseUrl(url).build();
    }

    record Config(UUID id, boolean enabled, JsonNode settings, String secretEnc) {}

    Optional<Config> config() {
        return db.one(Config.class, "select id, enabled, settings, secret_enc from integrations where provider = 'WHATSAPP'");
    }

    public boolean active() {
        return config().filter(c -> c.enabled && c.secretEnc != null).isPresent();
    }

    /** Teléfono en formato internacional sin signos. Los de nueve cifras se entienden españoles. */
    public static String phone(String raw) {
        String d = raw == null ? "" : raw.replaceAll("\\D", "");
        if (d.startsWith("00")) d = d.substring(2);
        if (d.length() == 9) d = "34" + d;
        if (d.length() < 10 || d.length() > 15) throw ApiException.invalid("El cliente no tiene un teléfono válido para WhatsApp");
        return d;
    }

    public void send(String phone, String text) {
        Config c = config().filter(x -> x.enabled && x.secretEnc != null).orElseThrow(() -> ApiException.invalid("WhatsApp no está configurado"));
        String token = Json.read(crypto.decryptText(c.secretEnc)).path("token").asString();
        try {
            http.post().uri("/{v}/{id}/messages", c.settings.path("apiVersion").asString("v23.0"), c.settings.path("phoneNumberId").asString()).header("Authorization", "Bearer " + token).contentType(MediaType.APPLICATION_JSON)
                    .body(Json.write(Map.of("messaging_product", "whatsapp", "to", phone, "type", "text", "text", Map.of("body", text)))).retrieve().toBodilessEntity();
            db.run("update integrations set last_used_at = now(), last_error = null where id = :id", "id", c.id);
        } catch (RestClientException e) {
            db.run("update integrations set last_error = :e where id = :id", "e", e.getClass().getSimpleName(), "id", c.id);
            throw new IllegalStateException("WhatsApp ha rechazado el envío");
        }
    }

    static boolean signed(String body, String header, String secret) {
        if (header == null || !header.startsWith("sha256=") || secret == null || secret.isBlank()) return false;
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return MessageDigest.isEqual(HexFormat.of().formatHex(mac.doFinal(body.getBytes(StandardCharsets.UTF_8))).getBytes(StandardCharsets.UTF_8), header.substring(7).getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Recepción de mensajes. Cada integración tiene su dirección y verifica la firma de Meta. */
    @RestController
    static class Webhook {
        private final Db db;
        private final Crypto crypto;
        private final TenantRunner tenants;
        private final org.springframework.beans.factory.ObjectProvider<es.folio.comms.CommsService> comms;

        Webhook(Db db, Crypto crypto, TenantRunner tenants, org.springframework.beans.factory.ObjectProvider<es.folio.comms.CommsService> comms) {
            this.comms = comms;
            this.db = db;
            this.crypto = crypto;
            this.tenants = tenants;
        }

        record Hook(UUID orgId, JsonNode settings, String secretEnc) {}
        record Known(UUID id, UUID responsibleId) {}

        private Optional<Hook> hook(UUID id) {
            return tenants.asSystem(() -> db.one(Hook.class, "select org_id, settings, secret_enc from integrations where id = :id and provider = 'WHATSAPP' and enabled and secret_enc is not null", "id", id));
        }

        @GetMapping(value = "/webhooks/whatsapp/{id}", produces = MediaType.TEXT_PLAIN_VALUE)
        ResponseEntity<String> verify(@PathVariable UUID id, @RequestParam("hub.mode") String mode, @RequestParam("hub.verify_token") String token, @RequestParam("hub.challenge") String challenge) {
            boolean ok = "subscribe".equals(mode) && challenge.matches("[\\w-]{1,200}") && hook(id).map(h -> MessageDigest.isEqual(Json.read(crypto.decryptText(h.secretEnc)).path("verifyToken").asString("").getBytes(StandardCharsets.UTF_8), token.getBytes(StandardCharsets.UTF_8))).orElse(false);
            return ok ? ResponseEntity.ok(challenge) : ResponseEntity.status(403).build();
        }

        @PostMapping("/webhooks/whatsapp/{id}")
        ResponseEntity<Void> receive(@PathVariable UUID id, @RequestHeader(value = "X-Hub-Signature-256", required = false) String signature, @RequestBody String body) {
            Hook h = hook(id).orElse(null);
            if (h == null || !signed(body, signature, Json.read(crypto.decryptText(h.secretEnc)).path("appSecret").asString(""))) return ResponseEntity.status(403).build();
            for (JsonNode e : Json.read(body).path("entry")) for (JsonNode c : e.path("changes")) {
                if (!h.settings.path("phoneNumberId").asString("").equals(c.path("value").path("metadata").path("phone_number_id").asString(""))) continue;
                for (JsonNode m : c.path("value").path("messages")) tenants.runInOrg(h.orgId, null, () -> store(m));
            }
            return ResponseEntity.ok().build();
        }

        private void store(JsonNode m) {
            String from = m.path("from").asString("").replaceAll("\\D", "");
            String key = "wa:" + m.path("id").asString("");
            if (from.isEmpty() || db.count("select count(*) from messages where idempotency_key = :k", "k", key) > 0) return;
            String text = "text".equals(m.path("type").asString("")) ? m.path("text").path("body").asString("") : "[Mensaje de tipo " + m.path("type").asString("desconocido").replaceAll("[^a-z]", "") + ": consúltelo en WhatsApp]";
            Known k = db.one(Known.class, "select id, responsible_id from clients where deleted_at is null and right(regexp_replace(coalesce(phone, ''), '\\D', '', 'g'), 9) = right(:p, 9) and length(regexp_replace(coalesce(phone, ''), '\\D', '', 'g')) >= 9 limit 1", "p", from).orElse(null);
            UUID thread = db.one(UUID.class, "select t.id from communication_threads t where t.channel = 'WHATSAPP' and t.status = 'ABIERTO' and exists (select 1 from messages x where x.thread_id = t.id and x.recipient = :p) order by t.last_message_at desc limit 1", "p", from)
                    .orElseGet(() -> db.insert("insert into communication_threads (channel, subject, client_id, created_by) values ('WHATSAPP', :s, :c, :u)", "s", "WhatsApp de +" + from, "c", k == null ? null : k.id, "u", k == null ? null : k.responsibleId));
            UUID id = db.insert("insert into messages (thread_id, direction, recipient, body, status, sent_at, idempotency_key) values (:t, 'ENTRANTE', :p, :b, 'RECIBIDO', now(), :k)", "t", thread, "p", from, "b", text.length() > 8000 ? text.substring(0, 8000) : text, "k", key);
            db.run("update communication_threads set awaiting_reply = true, last_message_at = now() where id = :t", "t", thread);
            comms.getObject().incoming(thread, id);
        }
    }
}
