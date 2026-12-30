package es.folio.ai;

import es.folio.audit.Audit;
import es.folio.common.ApiException;
import es.folio.common.Crypto;
import es.folio.common.Db;
import es.folio.common.FolioProperties;
import es.folio.security.Access;
import es.folio.security.Can;
import es.folio.security.Auth;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Alta, rotación y revocación de conexiones MCP. El token se enseña una sola vez y solo se guarda su huella. */
@RestController
@RequestMapping("/api/mcp-connections")
@RequiredArgsConstructor
class McpConnections {
    private final Db db;
    private final Audit audit;
    private final FolioProperties props;

    record Input(@NotBlank(message = "Ponga un nombre a la conexión") @Size(max = 80) String name, boolean canWrite, @Min(value = 1, message = "Entre 1 y 365 días") @Max(value = 365, message = "Entre 1 y 365 días") int days) {}
    record Row(UUID id, String name, String userName, String tokenHint, boolean canWrite, Instant expiresAt, Instant lastUsedAt, Instant revokedAt, Instant createdAt, boolean mine) {}
    record Owned(UUID id, String name) {}

    @GetMapping
    @Can("mcp.use")
    List<Row> list() {
        return db.list(Row.class, "select c.id, c.name, u.full_name user_name, c.token_hint, c.can_write, c.expires_at, c.last_used_at, c.revoked_at, c.created_at, c.user_id = :me mine from mcp_connections c join users u on u.id = c.user_id where (c.user_id = :me or " + Auth.can("users.manage") + ") order by c.revoked_at is not null, c.created_at desc limit 200", "me", Access.me());
    }

    @PostMapping
    @Can("mcp.use")
    @Transactional
    Map<String, Object> create(@Valid @RequestBody Input in) {
        if (db.count("select count(*) from mcp_connections where user_id = :me and revoked_at is null and expires_at > now()", "me", Access.me()) >= 10) throw ApiException.conflict("Ya tiene diez conexiones activas. Revoque alguna");
        String token = "folio_" + Crypto.randomToken();
        UUID id = db.insert("insert into mcp_connections (name, token_hash, token_hint, can_write, expires_at) values (:n, :h, :i, :w, now() + make_interval(days => :d))", "n", in.name.trim(), "h", Crypto.sha256(token), "i", hint(token), "w", in.canWrite, "d", in.days);
        audit.log("CREAR", "CONEXION_MCP", id, "Conexión " + in.name + (in.canWrite ? " (puede proponer cambios)" : " (solo lectura)"));
        return Map.of("id", id, "token", token, "url", props.baseUrl() + "/mcp");
    }

    private Owned owned(UUID id) {
        return db.one(Owned.class, "select id, name from mcp_connections where id = :id and revoked_at is null and (user_id = :me or " + Auth.can("users.manage") + ")", "id", id, "me", Access.me()).orElseThrow(() -> ApiException.notFound("Conexión"));
    }

    /** Solo la persona titular puede obtener un token nuevo. */
    @PostMapping("/{id}/rotate")
    @Can("mcp.use")
    @Transactional
    Map<String, Object> rotate(@PathVariable UUID id) {
        Owned c = owned(id);
        String token = "folio_" + Crypto.randomToken();
        if (db.run("update mcp_connections set token_hash = :h, token_hint = :i where id = :id and user_id = :me", "h", Crypto.sha256(token), "i", hint(token), "id", id, "me", Access.me()) == 0) throw ApiException.forbidden("Solo la persona titular puede renovar el token");
        audit.log("ROTAR", "CONEXION_MCP", id, "Token renovado: " + c.name);
        return Map.of("id", id, "token", token, "url", props.baseUrl() + "/mcp");
    }

    @DeleteMapping("/{id}")
    @Can("mcp.use")
    @Transactional
    void revoke(@PathVariable UUID id) {
        Owned c = owned(id);
        db.run("update mcp_connections set revoked_at = now() where id = :id", "id", id);
        audit.log("REVOCAR", "CONEXION_MCP", id, "Conexión revocada: " + c.name);
    }

    private static String hint(String token) {
        return "…" + token.substring(token.length() - 4);
    }
}
