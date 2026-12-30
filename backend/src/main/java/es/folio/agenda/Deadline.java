package es.folio.agenda;

import es.folio.common.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "deadlines")
@Getter
@Setter
public class Deadline extends BaseEntity {
    @Column(updatable = false)
    private UUID caseId;
    private String title;
    private UUID ruleId;
    private LocalDate notifiedOn;
    private LocalDate startsOn;
    private Integer quantity;
    private String unit;
    private LocalDate computedDueOn;
    private LocalDate dueOn;
    private Instant graceUntil;
    private String court;
    private String regionCode;
    private UUID localCalendarId;
    private UUID responsibleId;
    private String status = "PROPUESTO";
    private String origin = "MANUAL";
    private String notes;
    private UUID sourceDocumentId;
    @JdbcTypeCode(SqlTypes.JSON)
    private String calculation;
    private UUID confirmedBy;
    private Instant confirmedAt;
    private Instant completedAt;
    private UUID completedBy;
}
