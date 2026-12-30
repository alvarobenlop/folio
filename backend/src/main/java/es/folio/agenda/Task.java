package es.folio.agenda;

import es.folio.common.BaseEntity;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "tasks")
@Getter
@Setter
public class Task extends BaseEntity {
    private String title;
    private String description;
    private UUID caseId;
    private UUID clientId;
    private UUID assigneeId;
    private String priority = "MEDIA";
    private String status = "PENDIENTE";
    private LocalDate dueOn;
    private Instant completedAt;
    private String origin = "WEB";
}
