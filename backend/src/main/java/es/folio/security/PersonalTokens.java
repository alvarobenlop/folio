package es.folio.security;

import es.folio.common.Crypto;
import es.folio.common.Db;
import es.folio.tenant.TenantContext;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

/** Autentica conexiones MCP con un token personal revocable. Los permisos se leen en cada llamada. */
@Component
@RequiredArgsConstructor
public class PersonalTokens {
    private final Db db;

    public record Connection(UUID id, UUID userId, UUID orgId, String fullName, String email, String roleCode, UUID roleId, boolean canWrite, List<String> permissions) {}

    public Optional<Connection> find(String bearer) {
        if (bearer == null || !bearer.startsWith("folio_")) return Optional.empty();
        return TenantContext.call(new TenantContext.Scope(null, null, true), () -> {
            Optional<Connection> c = db.one(Connection.class, """
                    select t.id, t.user_id, t.org_id, u.full_name, u.email, r.code role_code, r.id role_id, t.can_write,
                           array(select permission from role_permissions rp where rp.role_id = r.id) permissions
                    from mcp_connections t join users u on u.id = t.user_id
                    join memberships m on m.user_id = t.user_id and m.org_id = t.org_id and m.active and m.client_id is null
                    join roles r on r.id = m.role_id join organizations o on o.id = t.org_id and o.active
                    where t.token_hash = :h and t.revoked_at is null and t.expires_at > now()""", "h", Crypto.sha256(bearer));
            c.filter(x -> x.permissions.contains("mcp.use")).ifPresent(x -> db.run("update mcp_connections set last_used_at = now() where id = :id and (last_used_at is null or last_used_at < now() - interval '1 minute')", "id", x.id));
            return c.filter(x -> x.permissions.contains("mcp.use"));
        });
    }

    public <T> T as(Connection c, String ip, Function<Connection, T> work) {
        var ctx = SecurityContextHolder.getContext();
        var previous = ctx.getAuthentication();
        ctx.setAuthentication(Auth.token(new CurrentUser(c.userId, c.orgId, null, c.fullName, c.email, c.roleCode, c.roleId, null, new HashSet<>(c.permissions), "MCP", ip), false));
        try {
            return TenantContext.call(new TenantContext.Scope(c.orgId, c.userId, false), () -> work.apply(c));
        } finally {
            ctx.setAuthentication(previous);
        }
    }
}
