package es.folio.comms;

import es.folio.agenda.Notifications;
import es.folio.automation.DomainEvent;
import es.folio.common.Db;
import es.folio.common.FolioProperties;
import es.folio.common.Mailer;
import es.folio.security.Auth;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** Avisa al cliente de novedades en su portal. El correo nunca lleva el contenido: solo invita a entrar. */
@Slf4j
@Component
@RequiredArgsConstructor
public class ClientNotifier {
    private final Db db;
    private final Notifications notifications;
    private final Mailer mailer;
    private final FolioProperties props;

    record Person(UUID id, String email) {}

    public void notify(UUID clientId, String type, String title, String link, String dedupe) {
        List<Person> people = db.list(Person.class, "select u.id, u.email from users u join memberships m on m.user_id = u.id where m.client_id = :c and m.active and u.password_hash is not null", "c", clientId);
        List<Person> fresh = people.stream().filter(p -> notifications.send(p.id, type, title, null, link, dedupe)).toList();
        if (fresh.isEmpty()) return;
        String org = db.one(String.class, "select name from organizations where id = :o", "o", Auth.user().orgId()).orElse("Su despacho");
        Runnable mail = () -> Thread.startVirtualThread(() -> fresh.forEach(p -> {
            try {
                mailer.send(p.email, "Novedades en el portal de " + org, "Hay novedades en su área privada. Por confidencialidad no las incluimos en este correo.\n\nAcceda aquí: " + props.baseUrl() + "/portal");
            } catch (RuntimeException e) {
                log.warn("No se pudo enviar el aviso del portal: {}", e.getClass().getSimpleName());
            }
        }));
        if (!TransactionSynchronizationManager.isSynchronizationActive()) mail.run();
        else TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                mail.run();
            }
        });
    }

    @EventListener
    void on(es.folio.automation.PortalNews n) {
        notify(n.clientId(), n.type(), n.title(), n.link(), n.dedupe());
    }

    @EventListener
    void on(DomainEvent e) {
        if ("DOCUMENTO_COMPARTIDO".equals(e.type())) notify((UUID) e.data().get("clientId"), "DOCUMENTO", "Nuevo documento: " + e.data().get("name"), "/portal/documentos", "doc-" + e.entityId() + "-" + e.occurrence());
    }
}
