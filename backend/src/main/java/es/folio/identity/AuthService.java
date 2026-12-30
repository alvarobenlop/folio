package es.folio.identity;

import es.folio.common.ApiException;
import es.folio.common.Crypto;
import es.folio.common.Db;
import es.folio.common.FolioProperties;
import es.folio.common.Mailer;
import es.folio.security.Auth;
import es.folio.security.CurrentUser;
import es.folio.security.RateLimiter;
import es.folio.security.Totp;
import es.folio.tenant.TenantRunner;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

/** Acceso, recuperación, MFA y sesiones. Trabaja en ámbito de sistema porque aún no hay despacho. */
@Slf4j
@Service
@RequiredArgsConstructor
public class AuthService {
    private static final int MAX_FAILED = 5;
    /** Hash válido de una contraseña aleatoria: iguala el tiempo de respuesta cuando el usuario no existe. */
    private static final String DUMMY = "$2a$12$C6UzMDM.H6dfI/f/IKcEeO7ZBpDk5rZ7m2b1eHq0b3xqUqO3sQpZu";

    private final Db db;
    private final TenantRunner tenants;
    private final PasswordEncoder encoder;
    private final Crypto crypto;
    private final Mailer mailer;
    private final RateLimiter limiter;
    private final FolioProperties props;
    private final Clock clock;

    record UserRow(UUID id, String email, String fullName, String passwordHash, boolean mfaEnabled, String mfaSecretEnc, long mfaLastStep, List<String> recoveryCodes, int failedAttempts, Instant lockedUntil) {}
    public record Login(String token, boolean mfaRequired) {}
    public record OrgOption(UUID id, String name) {}
    record TokenRow(UUID id, UUID userId, UUID orgId, String kind) {}

    private static final String USER = "select id, email, full_name, password_hash, mfa_enabled, mfa_secret_enc, coalesce(mfa_last_step, 0) mfa_last_step, recovery_codes, failed_attempts, locked_until from users ";

    public Login login(String email, String password, String ip, String agent) {
        String mail = email.trim().toLowerCase(Locale.ROOT);
        if (!limiter.allow("login-ip:" + ip, 60) || !limiter.allow("login:" + ip + mail, 10)) throw ApiException.tooMany("Demasiados intentos. Espere un minuto");
        // El fallo se registra en su propia transacción: lanzar dentro la revertiría.
        Optional<Login> ok = tenants.asSystem(() -> {
            Optional<UserRow> found = db.one(UserRow.class, USER + "where lower(email) = :m for no key update", "m", mail);
            boolean matches = encoder.matches(password, found.map(UserRow::passwordHash).orElse(DUMMY));
            if (found.isEmpty()) {
                access(null, null, mail, "ACCESO", false, ip, agent);
                return Optional.empty();
            }
            UserRow u = found.get();
            boolean locked = u.lockedUntil != null && u.lockedUntil.isAfter(clock.instant());
            List<OrgOption> orgs = organizations(u.id);
            if (!matches || locked || orgs.isEmpty()) {
                if (!locked) fail(u.id);
                access(orgs.isEmpty() ? null : orgs.getFirst().id, u.id, mail, locked ? "CUENTA_BLOQUEADA" : "ACCESO", false, ip, agent);
                return Optional.empty();
            }
            UUID org = orgs.getFirst().id;
            // Con segundo factor, los fallos solo se olvidan al completarlo: repetir la contraseña no regala más intentos.
            db.run("update users set failed_attempts = case when mfa_enabled then failed_attempts else 0 end, locked_until = null, last_login_at = now() where id = :id", "id", u.id);
            access(org, u.id, mail, u.mfaEnabled ? "ACCESO_PENDIENTE_MFA" : "ACCESO", true, ip, agent);
            return Optional.of(new Login(openSession(u.id, org, u.mfaEnabled, ip, agent), u.mfaEnabled));
        });
        return ok.orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "CREDENCIALES", "Correo o contraseña incorrectos, o cuenta bloqueada temporalmente", Map.of()));
    }

    /** Cuenta un fallo de contraseña o de segundo factor. A los cinco bloquea la cuenta 15 minutos. */
    private void fail(UUID user) {
        db.run("""
                update users set failed_attempts = case when failed_attempts + 1 >= :max then 0 else failed_attempts + 1 end,
                       locked_until = case when failed_attempts + 1 >= :max then now() + interval '15 minutes' else locked_until end where id = :id""", "id", user, "max", MAX_FAILED);
    }

    private String openSession(UUID user, UUID org, boolean mfaPending, String ip, String agent) {
        String token = Crypto.randomToken();
        db.run("insert into sessions (token_hash, user_id, org_id, mfa_pending, ip, user_agent, expires_at) values (:h, :u, :o, :p, :ip, :ua, :exp)",
                "h", Crypto.sha256(token), "u", user, "o", org, "p", mfaPending, "ip", ip, "ua", agent == null ? null : agent.substring(0, Math.min(agent.length(), 300)),
                "exp", clock.instant().plus(mfaPending ? 10 : props.sessionHours() * 60L, ChronoUnit.MINUTES));
        return token;
    }

    /** Completa el segundo factor y rota el token de sesión. */
    public String completeMfa(String code, String ip, String agent) {
        CurrentUser me = Auth.user();
        if (!limiter.allow("mfa:" + me.userId(), 8)) throw ApiException.tooMany("Demasiados intentos. Espere un minuto");
        Optional<String> token = tenants.asSystem(() -> {
            UserRow u = user(me.userId());
            boolean locked = u.lockedUntil != null && u.lockedUntil.isAfter(clock.instant());
            boolean valid = !locked && checkCode(u, code);
            access(me.orgId(), u.id, u.email, locked ? "CUENTA_BLOQUEADA" : "MFA", valid, ip, agent);
            if (!valid) {
                if (!locked) fail(u.id);
                return Optional.empty();
            }
            db.run("update users set failed_attempts = 0 where id = :id", "id", u.id);
            db.run("update sessions set revoked_at = now() where id = :id", "id", me.sessionId());
            return Optional.of(openSession(u.id, me.orgId(), false, ip, agent));
        });
        return token.orElseThrow(() -> ApiException.field("code", "Código incorrecto, ya utilizado o cuenta bloqueada temporalmente"));
    }

    private boolean checkCode(UserRow u, String code) {
        long step = Totp.match(crypto.decryptText(u.mfaSecretEnc), code, clock.instant().getEpochSecond(), u.mfaLastStep);
        if (step > 0) {
            db.run("update users set mfa_last_step = :s where id = :id", "s", step, "id", u.id);
            return true;
        }
        String h = Crypto.sha256(String.valueOf(code).trim().toUpperCase(Locale.ROOT));
        return db.run("update users set recovery_codes = array_remove(recovery_codes, :h) where id = :id and :h = any(recovery_codes)", "h", h, "id", u.id) == 1;
    }

    private UserRow user(UUID id) {
        return db.one(UserRow.class, USER + "where id = :id for no key update", "id", id).orElseThrow(() -> ApiException.notFound("Usuario"));
    }

    private List<OrgOption> organizations(UUID user) {
        return db.list(OrgOption.class, "select o.id, o.name from memberships m join organizations o on o.id = m.org_id where m.user_id = :u and m.active and o.active order by m.created_at", "u", user);
    }

    public List<OrgOption> myOrganizations() {
        return tenants.asSystem(() -> organizations(Auth.user().userId()));
    }

    public void switchOrganization(UUID org) {
        CurrentUser me = Auth.user();
        tenants.asSystem(() -> {
            if (organizations(me.userId()).stream().noneMatch(o -> o.id.equals(org))) throw ApiException.notFound("Despacho");
            access(org, me.userId(), me.email(), "CAMBIO_DESPACHO", true, me.ip(), null);
            return db.run("update sessions set org_id = :o where id = :s", "o", org, "s", me.sessionId());
        });
    }

    public void logout() {
        Auth.find().ifPresent(me -> tenants.asSystem(() -> {
            access(me.orgId(), me.userId(), me.email(), "CIERRE_SESION", true, me.ip(), null);
            return db.run("update sessions set revoked_at = now() where id = :id", "id", me.sessionId());
        }));
    }

    // ---------- Contraseñas y enlaces de un solo uso ----------

    /** Se atiende aparte: ni el resultado ni el tiempo de respuesta dicen si la cuenta existe, aunque el correo falle. */
    public void forgot(String email, String ip) {
        String mail = email.trim().toLowerCase(Locale.ROOT);
        if (!limiter.allow("forgot:" + ip, 10) || !limiter.allow("forgot:" + mail, 3)) return;
        Thread.startVirtualThread(() -> {
            try {
                record Letter(UserRow user, String token) {}
                Optional<Letter> letter = tenants.asSystem(() -> db.one(UserRow.class, USER + "where lower(email) = :m", "m", mail).filter(u -> !organizations(u.id).isEmpty()).map(u -> new Letter(u, issue("RECUPERACION", u.id, null, 60))));
                letter.ifPresent(l -> mailer.send(l.user.email, "Restablecer su contraseña", "Hola, " + l.user.fullName + ":\n\nPara elegir una contraseña nueva abra este enlace (válido durante 1 hora):\n"
                        + props.baseUrl() + "/restablecer?token=" + l.token + "\n\nSi no lo ha solicitado, ignore este mensaje."));
            } catch (RuntimeException e) {
                log.warn("No se pudo enviar el enlace para recuperar la contraseña: {}", e.getClass().getSimpleName());
            }
        });
    }

    /** Emite un token de un solo uso; en la base de datos solo queda su huella. */
    String issue(String kind, UUID user, UUID org, int minutes) {
        String token = Crypto.randomToken();
        db.run("update auth_tokens set used_at = now() where user_id = :u and kind = :k and used_at is null", "u", user, "k", kind);
        db.run("insert into auth_tokens (kind, token_hash, user_id, org_id, expires_at) values (:k, :h, :u, :o, :e)",
                "k", kind, "h", Crypto.sha256(token), "u", user, "o", org, "e", clock.instant().plus(minutes, ChronoUnit.MINUTES));
        return token;
    }

    private TokenRow consume(String token, String... kinds) {
        return db.one(TokenRow.class, "update auth_tokens set used_at = now() where token_hash = :h and kind = any(:k::text[]) and used_at is null and expires_at > now() returning id, user_id, org_id, kind",
                "h", Crypto.sha256(token), "k", Db.array(List.of(kinds))).orElseThrow(() -> ApiException.invalid("El enlace no es válido o ha caducado"));
    }

    /** Sirve tanto para recuperar como para activar una cuenta invitada (ambos prueban el control del correo). */
    public void reset(String token, String password, String ip) {
        if (!limiter.allow("reset:" + ip, 10)) throw ApiException.tooMany("Demasiados intentos. Espere un minuto");
        tenants.asSystem(() -> {
            TokenRow t = consume(token, "RECUPERACION", "INVITACION");
            UserRow u = user(t.userId);
            checkPolicy(password, u.email);
            db.run("update users set password_hash = :p, email_verified_at = coalesce(email_verified_at, now()), failed_attempts = 0, locked_until = null where id = :id", "p", encoder.encode(password), "id", u.id);
            db.run("update sessions set revoked_at = now() where user_id = :id and revoked_at is null", "id", u.id);
            access(t.orgId, u.id, u.email, t.kind.equals("INVITACION") ? "CUENTA_ACTIVADA" : "CONTRASENA_RESTABLECIDA", true, ip, null);
            return null;
        });
    }

    public void changePassword(String current, String next) {
        CurrentUser me = Auth.user();
        if (!limiter.allow("pwd:" + me.userId(), 5)) throw ApiException.tooMany("Demasiados intentos. Espere un minuto");
        tenants.asSystem(() -> {
            UserRow u = user(me.userId());
            if (!encoder.matches(current, u.passwordHash)) throw ApiException.field("current", "La contraseña actual no es correcta");
            checkPolicy(next, u.email);
            db.run("update users set password_hash = :p where id = :id", "p", encoder.encode(next), "id", u.id);
            db.run("update sessions set revoked_at = now() where user_id = :id and id <> :s and revoked_at is null", "id", u.id, "s", me.sessionId());
            access(me.orgId(), u.id, u.email, "CONTRASENA_CAMBIADA", true, me.ip(), null);
            return null;
        });
    }

    static void checkPolicy(String p, String email) {
        if (p == null || p.length() < 12) throw ApiException.field("password", "Use al menos 12 caracteres");
        if (p.length() > 72) throw ApiException.field("password", "Use como máximo 72 caracteres");
        if (p.toLowerCase(Locale.ROOT).contains(email.split("@")[0].toLowerCase(Locale.ROOT))) throw ApiException.field("password", "No incluya su correo en la contraseña");
        if (p.chars().distinct().count() < 5) throw ApiException.field("password", "Es demasiado repetitiva");
    }

    public void sendVerification() {
        CurrentUser me = Auth.user();
        if (!limiter.allow("verify:" + me.userId(), 3)) throw ApiException.tooMany("Ya se ha enviado. Espere un minuto");
        tenants.asSystem(() -> mailer.send(me.email(), "Verifique su correo", "Confirme su dirección abriendo este enlace:\n" + props.baseUrl() + "/verificar?token=" + issue("VERIFICACION", me.userId(), me.orgId(), 1440)));
    }

    public void verifyEmail(String token) {
        tenants.asSystem(() -> db.run("update users set email_verified_at = now() where id = :id", "id", consume(token, "VERIFICACION").userId));
    }

    // ---------- MFA ----------

    public Map<String, String> setupMfa() {
        CurrentUser me = Auth.user();
        String secret = Totp.newSecret();
        tenants.asSystem(() -> {
            if (user(me.userId()).mfaEnabled) throw ApiException.conflict("La verificación en dos pasos ya está activa");
            return db.run("update users set mfa_secret_enc = :s, mfa_last_step = 0 where id = :id", "s", crypto.encryptText(secret), "id", me.userId());
        });
        return Map.of("secret", secret, "uri", "otpauth://totp/Folio:" + me.email() + "?secret=" + secret + "&issuer=Folio");
    }

    public List<String> enableMfa(String code) {
        CurrentUser me = Auth.user();
        if (!limiter.allow("mfa:" + me.userId(), 8)) throw ApiException.tooMany("Demasiados intentos. Espere un minuto");
        return tenants.asSystem(() -> {
            UserRow u = user(me.userId());
            if (u.mfaSecretEnc == null || u.mfaEnabled || !checkCode(u, code)) throw ApiException.field("code", "Código incorrecto");
            List<String> codes = new ArrayList<>();
            for (int i = 0; i < 8; i++) codes.add(Crypto.sha256(Crypto.randomBytes(16)).substring(0, 10).toUpperCase(Locale.ROOT));
            db.run("update users set mfa_enabled = true, recovery_codes = :c::text[] where id = :id", "c", Db.array(codes.stream().map(Crypto::sha256).toList()), "id", u.id);
            access(me.orgId(), u.id, u.email, "MFA_ACTIVADA", true, me.ip(), null);
            return codes;
        });
    }

    public void disableMfa(String password) {
        CurrentUser me = Auth.user();
        if (!limiter.allow("pwd:" + me.userId(), 5)) throw ApiException.tooMany("Demasiados intentos. Espere un minuto");
        tenants.asSystem(() -> {
            UserRow u = user(me.userId());
            if (!encoder.matches(password, u.passwordHash)) throw ApiException.field("password", "Contraseña incorrecta");
            db.run("update users set mfa_enabled = false, mfa_secret_enc = null, recovery_codes = '{}' where id = :id", "id", u.id);
            access(me.orgId(), u.id, u.email, "MFA_DESACTIVADA", true, me.ip(), null);
            return null;
        });
    }

    // ---------- Sesiones ----------

    public List<Map<String, Object>> sessions() {
        CurrentUser me = Auth.user();
        return tenants.asSystem(() -> db.maps("select id, ip, user_agent, created_at, last_seen_at, id = :s as current from sessions where user_id = :u and revoked_at is null and expires_at > now() order by last_seen_at desc", "u", me.userId(), "s", me.sessionId()));
    }

    public void revokeSession(UUID id) {
        CurrentUser me = Auth.user();
        int n = tenants.asSystem(() -> db.run("update sessions set revoked_at = now() where user_id = :u and revoked_at is null and (:id::uuid is null and id <> :s or id = :id)", "u", me.userId(), "id", id, "s", me.sessionId()));
        if (id != null && n == 0) throw ApiException.notFound("Sesión");
    }

    private void access(UUID org, UUID user, String email, String event, boolean ok, String ip, String agent) {
        db.run("insert into access_log (org_id, user_id, email, event, success, ip, user_agent) values (:o, :u, :m, :e, :ok, :ip, :ua)",
                "o", org, "u", user, "m", email, "e", event, "ok", ok, "ip", ip, "ua", agent == null ? null : agent.substring(0, Math.min(agent.length(), 300)));
    }
}
