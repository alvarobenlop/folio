package es.folio.security;

import java.util.Set;
import java.util.UUID;

/** Identidad efectiva de la petición, ya resuelta para un despacho concreto. */
public record CurrentUser(UUID userId, UUID orgId, UUID sessionId, String fullName, String email, String roleCode, UUID roleId,
                          UUID clientId, Set<String> permissions, String origin, String ip) {
    public boolean has(String permission) {
        return permissions.contains(permission);
    }

    public CurrentUser withOrigin(String newOrigin) {
        return new CurrentUser(userId, orgId, sessionId, fullName, email, roleCode, roleId, clientId, permissions, newOrigin, ip);
    }
}
