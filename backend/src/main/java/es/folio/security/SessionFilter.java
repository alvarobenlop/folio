package es.folio.security;

import es.folio.common.Crypto;
import es.folio.common.Db;
import es.folio.common.ErrorHandler;
import es.folio.common.FolioProperties;
import es.folio.common.Json;
import es.folio.tenant.TenantContext;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.MediaType;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/** Resuelve la cookie de sesión opaca, fija identidad y despacho, y limita el ritmo por usuario. */
@Slf4j
public class SessionFilter extends OncePerRequestFilter {
    public static final String COOKIE = "FOLIO_SESSION";
    private final Db db;
    private final RateLimiter limiter;
    private final FolioProperties props;

    SessionFilter(Db db, RateLimiter limiter, FolioProperties props) {
        this.db = db;
        this.limiter = limiter;
        this.props = props;
    }

    /** Las páginas y los archivos estáticos son públicos: ni consultan la sesión ni gastan el límite de ritmo. */
    @Override
    protected boolean shouldNotFilter(HttpServletRequest req) {
        String path = req.getRequestURI();
        return !path.startsWith("/api/") && !path.startsWith("/v3/") && !path.startsWith("/swagger");
    }

    record SessionRow(UUID id, UUID userId, UUID orgId, String fullName, String email, String roleCode, UUID roleId, UUID clientId, boolean mfaPending, boolean stale, List<String> permissions) {}

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain) throws ServletException, IOException {
        try {
            Optional<SessionRow> row;
            try {
                row = cookie(req).flatMap(this::load);
            } catch (DataAccessResourceFailureException e) {
                log.error("Base de datos no disponible: {}", e.getMostSpecificCause().getMessage());
                refuse(res, 503, "NO_DISPONIBLE", ErrorHandler.UNAVAILABLE);
                return;
            }
            if (row.isPresent()) {
                SessionRow s = row.get();
                if (!limiter.allow("api:" + s.userId, props.rateLimitPerMinute())) {
                    refuse(res, 429, "DEMASIADAS_SOLICITUDES", "Demasiadas solicitudes. Espere un momento");
                    return;
                }
                CurrentUser u = new CurrentUser(s.userId, s.orgId, s.id, s.fullName, s.email, s.roleCode, s.roleId, s.clientId, new HashSet<>(s.permissions), "WEB", req.getRemoteAddr());
                SecurityContextHolder.getContext().setAuthentication(Auth.token(u, s.mfaPending));
                TenantContext.set(s.orgId, s.userId);
            }
            chain.doFilter(req, res);
        } finally {
            TenantContext.clear();
            SecurityContextHolder.clearContext();
        }
    }

    private static void refuse(HttpServletResponse res, int status, String code, String message) throws IOException {
        res.setStatus(status);
        res.setContentType(MediaType.APPLICATION_JSON_VALUE);
        res.setCharacterEncoding("UTF-8");
        res.getWriter().write(Json.write(Map.of("status", status, "code", code, "message", message, "fields", Map.of())));
    }

    static Optional<String> cookie(HttpServletRequest req) {
        if (req.getCookies() != null) for (Cookie c : req.getCookies()) if (COOKIE.equals(c.getName())) return Optional.of(c.getValue());
        return Optional.empty();
    }

    private Optional<SessionRow> load(String token) {
        String hash = Crypto.sha256(token);
        return TenantContext.call(new TenantContext.Scope(null, null, true), () -> {
            Optional<SessionRow> r = db.one(SessionRow.class, """
                    select s.id, s.user_id, s.org_id, u.full_name, u.email, r.code role_code, r.id role_id, m.client_id, s.mfa_pending,
                           s.last_seen_at < now() - interval '1 minute' stale,
                           array(select permission from role_permissions rp where rp.role_id = r.id) permissions
                    from sessions s join users u on u.id = s.user_id
                    join memberships m on m.user_id = s.user_id and m.org_id = s.org_id and m.active
                    join roles r on r.id = m.role_id join organizations o on o.id = s.org_id and o.active
                    where s.token_hash = :h and s.revoked_at is null and s.expires_at > now()
                      and s.last_seen_at > now() - make_interval(mins => :idle)""", "h", hash, "idle", props.sessionIdleMinutes());
            r.filter(SessionRow::stale).ifPresent(s -> db.run("update sessions set last_seen_at = now() where id = :id", "id", s.id));
            return r;
        });
    }
}
