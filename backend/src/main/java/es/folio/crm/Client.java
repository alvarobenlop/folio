package es.folio.crm;

import es.folio.common.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "clients")
@Getter
@Setter
public class Client extends BaseEntity {
    private String kind;
    private String firstName;
    private String lastName;
    private String legalName;
    private String taxId;
    private LocalDate birthDate;
    private String phone;
    private String email;
    private String address;
    private String postalCode;
    private String city;
    private String province;
    private String country = "España";
    private String status = "ACTIVO";
    private LocalDate since;
    private String source;
    private UUID responsibleId;
    private String notes;
    private String commPreference = "EMAIL";
    private LocalDate privacyInformedAt;
    private boolean marketingConsent;
    @Column(insertable = false, updatable = false)
    private String displayName;

    public String name() {
        return "PERSONA_JURIDICA".equals(kind) ? legalName : (firstName + (lastName == null ? "" : " " + lastName)).trim();
    }
}
