package es.folio.crm;

import es.folio.common.BaseEntity;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "leads")
@Getter
@Setter
public class Lead extends BaseEntity {
    private String name;
    private String taxId;
    private String email;
    private String phone;
    private String source;
    private String area;
    private String matter;
    private String status = "NUEVO";
    private BigDecimal estimatedValue;
    private String nextAction;
    private LocalDate followUpOn;
    private UUID responsibleId;
    private String notes;
    private UUID clientId;
    private Instant convertedAt;
}
