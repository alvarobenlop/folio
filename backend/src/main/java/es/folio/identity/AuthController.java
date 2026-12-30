package es.folio.identity;

import es.folio.common.Db;
import es.folio.common.FolioProperties;
import es.folio.security.Auth;
import es.folio.security.CurrentUser;
import es.folio.security.SessionFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
class AuthController {
    private final AuthService auth;
    private final Db db;
    private final FolioProperties props;

    record LoginRequest(@NotBlank(message = "Indique su correo") @Email(message = "Correo no válido") String email, @NotBlank(message = "Indique su contraseña") String password) {}
    record CodeRequest(@NotBlank(message = "Indique el código") String code) {}
    record EmailRequest(@NotBlank(message = "Indique su correo") @Email(message = "Correo no válido") String email) {}
    record ResetRequest(@NotBlank String token, @NotBlank(message = "Indique la contraseña nueva") String password) {}
    record ChangeRequest(@NotBlank(message = "Indique su contraseña actual") String current, @NotBlank(message = "Indique la contraseña nueva") String password) {}
    record PasswordRequest(@NotBlank(message = "Indique su contraseña") String password) {}
    record TokenRequest(@NotBlank String token) {}
    record OrgRequest(@NotNull UUID orgId) {}
    record ProfileRequest(@NotBlank(message = "Indique su nombre") String fullName, String phone) {}

    /** Estado de la sesión. También entrega la cookie CSRF que usa la SPA. */
    @GetMapping("/session")
    Map<String, Object> session(Authentication a, org.springframework.security.web.csrf.CsrfToken csrf) {
        csrf.getToken();
        Map<String, Object> out = new LinkedHashMap<>();
        CurrentUser u = Auth.find().orElse(null);
        out.put("authenticated", u != null);
        if (u == null) return out;
        boolean pending = a.getAuthorities().stream().anyMatch(g -> "mfa.pending".equals(g.getAuthority()));
        out.put("mfaPending", pending);
        if (pending) return out;
        out.put("user", Map.of("id", u.userId(), "name", u.fullName(), "email", u.email(), "role", u.roleCode(), "portal", u.clientId() != null));
        out.put("permissions", u.permissions().stream().sorted().toList());
        out.putAll(db.maps("select mfa_enabled, email_verified_at is not null email_verified, phone from users where id = :id", "id", u.userId()).getFirst());
        out.put("organization", db.maps("select id, name, timezone, region_code, default_irpf, invoice_due_days, document_max_mb, ai_provider, ai_anonymize from organizations where id = :id", "id", u.orgId()).getFirst());
        out.put("organizations", auth.myOrganizations());
        return out;
    }

    @PostMapping("/login")
    Map<String, Object> login(@Valid @RequestBody LoginRequest r, HttpServletRequest q, HttpServletResponse s) {
        AuthService.Login l = auth.login(r.email, r.password, q.getRemoteAddr(), q.getHeader(HttpHeaders.USER_AGENT));
        cookie(s, l.token(), Duration.ofHours(props.sessionHours()));
        return Map.of("mfaRequired", l.mfaRequired());
    }

    @PostMapping("/mfa")
    void mfa(@Valid @RequestBody CodeRequest r, HttpServletRequest q, HttpServletResponse s) {
        cookie(s, auth.completeMfa(r.code, q.getRemoteAddr(), q.getHeader(HttpHeaders.USER_AGENT)), Duration.ofHours(props.sessionHours()));
    }

    @PostMapping("/logout")
    void logout(HttpServletResponse s) {
        auth.logout();
        cookie(s, "", Duration.ZERO);
    }

    @PostMapping("/password/forgot")
    void forgot(@Valid @RequestBody EmailRequest r, HttpServletRequest q) {
        auth.forgot(r.email, q.getRemoteAddr());
    }

    @PostMapping("/password/reset")
    void reset(@Valid @RequestBody ResetRequest r, HttpServletRequest q) {
        auth.reset(r.token, r.password, q.getRemoteAddr());
    }

    @PostMapping("/password/change")
    void change(@Valid @RequestBody ChangeRequest r) {
        auth.changePassword(r.current, r.password);
    }

    @PostMapping("/verify-email/send")
    void sendVerify() {
        auth.sendVerification();
    }

    @PostMapping("/verify-email")
    void verify(@Valid @RequestBody TokenRequest r) {
        auth.verifyEmail(r.token);
    }

    @PostMapping("/mfa/setup")
    Map<String, String> mfaSetup() {
        return auth.setupMfa();
    }

    @PostMapping("/mfa/enable")
    Map<String, List<String>> mfaEnable(@Valid @RequestBody CodeRequest r) {
        return Map.of("recoveryCodes", auth.enableMfa(r.code));
    }

    @PostMapping("/mfa/disable")
    void mfaDisable(@Valid @RequestBody PasswordRequest r) {
        auth.disableMfa(r.password);
    }

    @GetMapping("/sessions")
    List<Map<String, Object>> sessions() {
        return auth.sessions();
    }

    @DeleteMapping("/sessions/{id}")
    void revoke(@PathVariable UUID id) {
        auth.revokeSession(id);
    }

    @DeleteMapping("/sessions")
    void revokeOthers() {
        auth.revokeSession(null);
    }

    @PostMapping("/switch-org")
    void switchOrg(@Valid @RequestBody OrgRequest r) {
        auth.switchOrganization(r.orgId);
    }

    @PutMapping("/profile")
    void profile(@Valid @RequestBody ProfileRequest r) {
        db.run("update users set full_name = :n, phone = :p where id = :id", "n", r.fullName.trim(), "p", r.phone, "id", Auth.user().userId());
    }

    @GetMapping("/access-log")
    List<Map<String, Object>> myAccess() {
        return db.maps("select event, success, ip, user_agent, at from access_log where user_id = :u order by at desc limit 30", "u", Auth.user().userId());
    }

    private void cookie(HttpServletResponse s, String value, Duration age) {
        s.addHeader(HttpHeaders.SET_COOKIE, ResponseCookie.from(SessionFilter.COOKIE, value).httpOnly(true).secure(props.cookieSecure()).sameSite("Strict").path("/").maxAge(age).build().toString());
    }
}
