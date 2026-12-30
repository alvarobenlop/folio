package es.folio.integrations;

import es.folio.ai.AiProvider;
import es.folio.audit.Audit;
import es.folio.common.ApiException;
import es.folio.common.Crypto;
import es.folio.common.Db;
import es.folio.common.FolioProperties;
import es.folio.common.Json;
import es.folio.common.Mailer;
import es.folio.security.Access;
import es.folio.security.Can;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;

/** Estado real de cada integración: qué funciona, qué está simulado y qué no está disponible. */
@RestController
@RequestMapping("/api/integrations")
@RequiredArgsConstructor
class IntegrationController {
    private final Db db;
    private final Crypto crypto;
    private final Audit audit;
    private final Mailer mailer;
    private final FolioProperties props;
    private final List<AiProvider> providers;

    /** state: ACTIVA, CONFIGURABLE, SERVIDOR (requiere variables de entorno), SIMULADA o NO_DISPONIBLE. */
    record Item(String code, String name, String state, String detail) {}
    record WhatsAppInput(boolean enabled, @Pattern(regexp = "\\d{5,25}", message = "Solo números") String phoneNumberId, @Pattern(regexp = "v\\d{1,2}\\.\\d", message = "Por ejemplo, v23.0") String apiVersion, @Size(max = 600) String token, @Size(max = 200) String appSecret, @Size(max = 200) String verifyToken) {}

    @GetMapping
    @Can("integrations.manage")
    Map<String, Object> list() {
        List<Item> l = new ArrayList<>();
        l.add(new Item("CORREO", "Correo saliente (SMTP)", mailer.real() ? "ACTIVA" : "SIMULADA", mailer.real() ? "Los correos se envían desde " + props.mail().from() : "Modo demostración: los mensajes se guardan en el servidor y no se envían. Se activa con MAIL_MODE=smtp"));
        Map<String, Object> wa = whatsapp();
        l.add(new Item("WHATSAPP", "WhatsApp Business (API oficial)", Boolean.TRUE.equals(wa.get("enabled")) ? "ACTIVA" : "CONFIGURABLE", "Requiere una cuenta de WhatsApp Business verificada por Meta. Sin configurar, los envíos se registran como simulados"));
        for (AiProvider p : providers) l.add(new Item(p.name(), p.name().equals("ANTHROPIC") ? "Claude (Anthropic)" : "OpenAI o compatible", p.available() ? "ACTIVA" : "SERVIDOR", p.available() ? "Modelo " + p.model() : "Requiere la clave en las variables de entorno del servidor"));
        l.add(new Item("MCP", "Clientes de IA por MCP", "ACTIVA", "Cada persona crea su conexión con token propio en Asistente IA"));
        l.add(new Item("ICS", "Calendario (iCalendar)", "ACTIVA", "La agenda se descarga como archivo .ics desde Agenda"));
        l.add(new Item("ALMACEN", "Almacenamiento de documentos", "ACTIVA", "s3".equalsIgnoreCase(props.storage().type()) ? "Servicio compatible con S3" : "Carpeta privada del servidor, con cifrado"));
        l.add(new Item("ANTIVIRUS", "Análisis antimalware (ClamAV)", props.clamav().host() == null || props.clamav().host().isBlank() ? "SERVIDOR" : "ACTIVA", "Sin ClamAV solo se comprueban el tipo real del archivo y la firma de prueba EICAR"));
        l.add(new Item("FIRMA", "Firma electrónica", "SIMULADA", "Firma de demostración sin validez jurídica. Preparada para conectar un prestador cualificado"));
        l.add(new Item("GMAIL", "Gmail y Google Calendar", "NO_DISPONIBLE", "Necesita una aplicación OAuth verificada por Google"));
        l.add(new Item("OUTLOOK", "Outlook y Microsoft 365", "NO_DISPONIBLE", "Necesita registrar la aplicación en Microsoft Entra"));
        l.add(new Item("LEXNET", "LexNET", "NO_DISPONIBLE", "No hay conexión con LexNET. Las notificaciones descargadas se importan en ZIP o PDF desde Plazos procesales"));
        l.add(new Item("VERIFACTU", "Remisión a la AEAT (VeriFactu)", "NO_DISPONIBLE", "Las facturas se encadenan con la huella publicada por la AEAT, pero no se remiten. La aplicación no está declarada conforme"));
        return Map.of("items", l, "whatsapp", wa);
    }

    private Map<String, Object> whatsapp() {
        record Row(UUID id, boolean enabled, JsonNode settings, boolean hasSecret, String lastError) {}
        Row r = db.one(Row.class, "select id, enabled, settings, secret_enc is not null has_secret, last_error from integrations where provider = 'WHATSAPP'").orElse(null);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("enabled", r != null && r.enabled);
        m.put("phoneNumberId", r == null ? null : r.settings.path("phoneNumberId").asString(null));
        m.put("apiVersion", r == null ? "v23.0" : r.settings.path("apiVersion").asString("v23.0"));
        m.put("hasSecret", r != null && r.hasSecret);
        m.put("lastError", r == null ? null : r.lastError);
        m.put("webhookUrl", r == null ? null : props.baseUrl() + "/webhooks/whatsapp/" + r.id);
        return m;
    }

    /** Las credenciales se guardan cifradas y nunca se devuelven. Dejarlas en blanco conserva las actuales. */
    @PutMapping("/whatsapp")
    @Can("integrations.manage")
    @Transactional
    Map<String, Object> saveWhatsapp(@Valid @RequestBody WhatsAppInput in) {
        String current = db.one(String.class, "select secret_enc from integrations where provider = 'WHATSAPP' and secret_enc is not null").map(crypto::decryptText).orElse("{}");
        Map<String, Object> secret = Json.map(Json.read(current));
        put(secret, "token", in.token);
        put(secret, "appSecret", in.appSecret);
        put(secret, "verifyToken", in.verifyToken);
        if (in.enabled && (in.phoneNumberId == null || !secret.keySet().containsAll(List.of("token", "appSecret", "verifyToken")))) throw ApiException.invalid("Para activarlo hacen falta el identificador del número, el token, el secreto de la aplicación y el token de verificación");
        db.run("insert into integrations (provider, enabled, settings, secret_enc, updated_by) values ('WHATSAPP', :e, :s::jsonb, :x, :me) on conflict (org_id, provider) do update set enabled = excluded.enabled, settings = excluded.settings, secret_enc = excluded.secret_enc, updated_by = excluded.updated_by, updated_at = now(), last_error = null",
                "e", in.enabled, "s", Json.write(Map.of("phoneNumberId", in.phoneNumberId == null ? "" : in.phoneNumberId, "apiVersion", in.apiVersion == null ? "v23.0" : in.apiVersion)), "x", secret.isEmpty() ? null : crypto.encryptText(Json.write(secret)), "me", Access.me());
        audit.log("CONFIGURACION", "INTEGRACION", null, "WhatsApp Business " + (in.enabled ? "activado" : "desactivado"));
        return whatsapp();
    }

    private static void put(Map<String, Object> m, String k, String v) {
        if (v != null && !v.isBlank()) m.put(k, v.trim());
    }
}
