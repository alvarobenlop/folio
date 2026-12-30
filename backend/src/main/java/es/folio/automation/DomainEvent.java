package es.folio.automation;

import java.util.Map;
import java.util.UUID;

/** Hecho de negocio ya confirmado. entityId + type identifica la ocurrencia para evitar duplicados. */
public record DomainEvent(String type, UUID entityId, Map<String, Object> data, String occurrence) {
    public DomainEvent(String type, UUID entityId, Map<String, Object> data) {
        this(type, entityId, data, "");
    }
}
