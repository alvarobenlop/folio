package es.folio.common;

import jakarta.mail.MessagingException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;

/** Correo del sistema. En modo demo NO envía: deja el mensaje en una carpeta local y lo declara así. */
@Slf4j
@Component
public class Mailer {
    public enum Result { ENVIADO, SIMULADO }

    private final FolioProperties.Mail cfg;
    private final JavaMailSender sender;

    public Mailer(FolioProperties props, ObjectProvider<JavaMailSender> sender, @Value("${spring.mail.host:}") String host) {
        this.cfg = props.mail();
        this.sender = sender.getIfAvailable();
        if (real() && (this.sender == null || host.isBlank())) throw new IllegalStateException("MAIL_MODE=smtp requiere SMTP_HOST");
    }

    public final boolean real() {
        return "smtp".equalsIgnoreCase(cfg.mode());
    }

    public record Attachment(String name, String mime, byte[] data) {}

    public Result send(String to, String subject, String body) {
        return send(to, subject, body, java.util.List.of());
    }

    public Result send(String to, String subject, String body, java.util.List<Attachment> files) {
        if (to == null || to.matches(".*[\\r\\n,;].*")) throw ApiException.invalid("Dirección de correo no válida");
        if (!real()) {
            try {
                Path dir = Files.createDirectories(Path.of(cfg.outbox()));
                Files.writeString(dir.resolve(System.currentTimeMillis() + "-" + UUID.randomUUID().toString().substring(0, 6) + ".txt"),
                        "MODO DEMO: mensaje no enviado\nPara: " + to + "\nAsunto: " + subject + (files.isEmpty() ? "" : "\nAdjuntos: " + String.join(", ", files.stream().map(Attachment::name).toList())) + "\n\n" + body, StandardCharsets.UTF_8);
            } catch (IOException e) {
                throw new IllegalStateException("No se pudo escribir la bandeja de salida de demostración", e);
            }
            return Result.SIMULADO;
        }
        try {
            var msg = sender.createMimeMessage();
            var h = new MimeMessageHelper(msg, !files.isEmpty(), "UTF-8");
            h.setFrom(cfg.from());
            h.setTo(to);
            h.setSubject(subject.replaceAll("[\\r\\n]", " "));
            h.setText(body);
            for (Attachment a : files) h.addAttachment(a.name, new org.springframework.core.io.ByteArrayResource(a.data), a.mime);
            sender.send(msg);
            return Result.ENVIADO;
        } catch (MessagingException e) {
            throw new IllegalStateException("No se pudo componer el correo", e);
        }
    }
}
