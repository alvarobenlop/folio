package es.folio.agenda;

import es.folio.common.BaseEntity;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "appointments")
@Getter
@Setter
public class Appointment extends BaseEntity {
    private String title;
    private String type;
    private Instant startsAt;
    private Instant endsAt;
    private String location;
    private UUID caseId;
    private UUID clientId;
    private UUID userId;
    private String notes;
    private boolean visibleToClient;
    private String status = "PROGRAMADA";
}
