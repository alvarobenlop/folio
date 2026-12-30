package es.folio.cases;

import es.folio.common.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "cases")
@Getter
@Setter
public class LegalCase extends BaseEntity {
    @Column(name = "year", updatable = false)
    private int year;
    @Column(updatable = false)
    private int number;
    @Column(updatable = false)
    private String reference;
    private String title;
    private UUID clientId;
    private UUID areaId;
    private String procedureType;
    private String jurisdiction;
    private UUID statusId;
    private String phase;
    private String court;
    private String judicialDistrict;
    private String courtNumber;
    private String nig;
    private LocalDate openedOn;
    private LocalDate closedOn;
    private UUID responsibleId;
    private String feeType = "FIJO";
    private BigDecimal agreedFee;
    private String description;
    private String notes;
    private boolean portalVisible;
    private String portalStatus;
}
