package es.folio.common;

import com.fasterxml.jackson.annotation.JsonIgnore;
import es.folio.tenant.TenantContext;
import jakarta.persistence.Column;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.MappedSuperclass;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.TenantId;

/** Raíz de los agregados: despacho, concurrencia optimista, autoría y borrado lógico. */
@MappedSuperclass
@Getter
@Setter
public abstract class BaseEntity {
    @Id
    @GeneratedValue
    private UUID id;
    /** Datos internos: no forman parte de ninguna respuesta. */
    @JsonIgnore
    @TenantId
    @Column(name = "org_id", updatable = false)
    private UUID orgId;
    @Version
    private int version;
    @Column(updatable = false)
    private Instant createdAt;
    @Column(updatable = false)
    private UUID createdBy;
    private Instant updatedAt;
    @JsonIgnore
    private Instant deletedAt;
    @JsonIgnore
    private UUID deletedBy;

    @PrePersist
    void onCreate() {
        createdAt = updatedAt = Instant.now();
        if (createdBy == null) createdBy = TenantContext.get().userId();
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = Instant.now();
    }

    public void softDelete() {
        deletedAt = Instant.now();
        deletedBy = TenantContext.get().userId();
    }

    public void restore() {
        deletedAt = null;
        deletedBy = null;
    }

    /** Concurrencia optimista de extremo a extremo: compara con la versión que vio el usuario. */
    public void expectVersion(Integer seen) {
        if (seen != null && seen != version) {
            throw new org.springframework.dao.OptimisticLockingFailureException("versión " + seen + " != " + version);
        }
    }
}
