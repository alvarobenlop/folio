package es.folio.automation;

import es.folio.agenda.Notifications;
import es.folio.common.Dates;
import es.folio.common.Db;
import es.folio.common.FolioProperties;
import es.folio.tenant.TenantRunner;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Avisos periódicos. Repetible sin efectos: cada aviso lleva una clave única. */
@Slf4j
@Component
@RequiredArgsConstructor
public class Reminders {
    private final Db db;
    private final TenantRunner tenants;
    private final Notifications notifications;
    private final ApplicationEventPublisher events;
    private final FolioProperties props;
    private final es.folio.billing.BillingService billing;

    record Org(UUID id, List<Integer> reminderDays) {}
    record Due(UUID id, UUID caseId, String title, String reference, LocalDate dueOn, UUID userId, String status) {}
    record Meeting(UUID id, String title, Instant startsAt, UUID userId) {}
    record Invoice(UUID id, String fullNumber, LocalDate dueDate, UUID clientId, UUID caseId, UUID userId) {}

    @Scheduled(fixedDelayString = "${REMINDERS_EVERY_MS:300000}", initialDelay = 15_000)
    void tick() {
        if (props.schedulerEnabled()) run(LocalDate.now());
    }

    public void run(LocalDate today) {
        for (Org o : tenants.asSystem(() -> db.list(Org.class, "select id, reminder_days from organizations where active"))) {
            try {
                tenants.runInOrg(o.id, null, () -> org(o, today));
            } catch (RuntimeException e) {
                log.error("Avisos del despacho {} sin completar", o.id, e);
            }
        }
    }

    private void org(Org o, LocalDate today) {
        int max = o.reminderDays.stream().mapToInt(Integer::intValue).max().orElse(3);
        for (Due d : db.list(Due.class, "select d.id, d.case_id, d.title, k.reference, d.due_on, d.responsible_id user_id, d.status from deadlines d join cases k on k.id = d.case_id where d.deleted_at is null and k.deleted_at is null and d.status in ('PROPUESTO','CONFIRMADO') and d.due_on between :a and :b", "a", today.minusDays(30), "b", today.plusDays(max))) {
            long left = ChronoUnit.DAYS.between(today, d.dueOn);
            String link = "/expedientes/" + d.caseId + "/plazos";
            if (left < 0) notifications.send(d.userId, "PLAZO_VENCIDO", "Plazo vencido sin cerrar: " + d.title, d.reference + ", venció el " + Dates.es(d.dueOn), link, "plazo-vencido-" + d.id + "-" + d.dueOn);
            else if (o.reminderDays.contains((int) left)) {
                String when = left == 0 ? "vence hoy" : left == 1 ? "vence mañana" : "vence en " + left + " días";
                notifications.send(d.userId, "PLAZO", d.title + " " + when, d.reference + ", " + Dates.es(d.dueOn) + (d.status.equals("PROPUESTO") ? ". Vencimiento sin confirmar" : ""), link, "plazo-" + d.id + "-" + d.dueOn + "-" + left);
                if (left > 0) events.publishEvent(new DomainEvent("PLAZO_PROXIMO", d.id, Map.of("name", d.title + " (" + d.reference + ")", "caseId", d.caseId, "dueOn", Dates.es(d.dueOn), "responsibleId", d.userId), d.dueOn + "-" + left));
            }
        }
        for (Meeting m : db.list(Meeting.class, "select id, title, starts_at, user_id from appointments where deleted_at is null and status = 'PROGRAMADA' and starts_at between now() and now() + interval '24 hours'")) {
            notifications.send(m.userId, "CITA", "Próxima cita: " + m.title, m.startsAt.atZone(java.time.ZoneId.systemDefault()).format(java.time.format.DateTimeFormatter.ofPattern("dd/MM 'a las' HH:mm")), "/agenda", "cita-24h-" + m.id + "-" + m.startsAt);
        }
        for (Due t : db.list(Due.class, "select id, case_id, title, null reference, due_on, assignee_id user_id, status from tasks where deleted_at is null and assignee_id is not null and status not in ('COMPLETADA','CANCELADA') and due_on between :a and :b", "a", today.minusDays(30), "b", today)) {
            notifications.send(t.userId, "TAREA", (t.dueOn.isBefore(today) ? "Tarea vencida: " : "Tarea para hoy: ") + t.title, null, "/tareas?abrir=" + t.id, "tarea-" + (t.dueOn.isBefore(today) ? "vencida-" : "hoy-") + t.id + "-" + t.dueOn);
        }
        for (Invoice i : db.list(Invoice.class, "select i.id, i.full_number, i.due_date, i.client_id, i.case_id, coalesce(k.responsible_id, i.issued_by) user_id from invoices i left join cases k on k.id = i.case_id where i.status in ('EMITIDA','PARCIAL') and i.type = 'F1' and i.due_date < :t and i.due_date > :min", "t", today, "min", today.minusDays(180))) {
            notifications.send(i.userId, "FACTURA_VENCIDA", "Factura vencida: " + i.fullNumber, "Venció el " + Dates.es(i.dueDate), "/facturacion/facturas/" + i.id, "factura-vencida-" + i.id);
            events.publishEvent(new DomainEvent("FACTURA_VENCIDA", i.id, i.caseId == null ? Map.of("name", i.fullNumber, "clientId", i.clientId, "responsibleId", i.userId) : Map.of("name", i.fullNumber, "clientId", i.clientId, "caseId", i.caseId, "responsibleId", i.userId)));
        }
        billing.runRecurring(today);
        db.run("update budgets set status = 'CADUCADO' where status = 'ENVIADO' and valid_until < :t", "t", today);
        db.run("update ai_actions set status = 'CADUCADA' where status = 'PENDIENTE' and expires_at < now()");
    }
}
