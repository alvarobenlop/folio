package es.folio.common;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties("folio")
public record FolioProperties(String baseUrl, String secretKey, boolean cookieSecure, int sessionHours, int sessionIdleMinutes,
                              boolean seedDemo, int rateLimitPerMinute, boolean schedulerEnabled,
                              Storage storage, Mail mail, Clamav clamav, Ocr ocr, Ai ai) {
    public record Storage(String type, String path, String s3Endpoint, String s3Region, String s3Bucket, String s3AccessKey, String s3SecretKey) {}
    public record Mail(String mode, String from, String outbox) {}
    public record Clamav(String host, int port) {}
    public record Ocr(java.util.List<String> command, String language) {}
    public record Ai(String anthropicKey, String anthropicModel, String openaiKey, String openaiModel, String openaiEmbeddingModel, String openaiBaseUrl, @DefaultValue("") String openaiReasoningEffort,
                     @DefaultValue("120") int timeoutSeconds, @DefaultValue("2000000") long dailyTokens) {}
}
