package es.folio.identity;

import es.folio.audit.Audit;
import es.folio.common.ApiException;
import es.folio.common.Db;
import es.folio.common.FolioProperties;
import es.folio.common.Mailer;
import es.folio.common.Page;
import es.folio.security.Access;
import es.folio.security.Auth;
import es.folio.security.Can;
import es.folio.security.CurrentUser;
import es.folio.security.Permissions;
import es.folio.tenant.TenantRunner;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;

/** Personas, roles, configuración del despacho, accesos y auditoría. */
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
class AdminController {
    private final Db db;
    private final Audit audit;
    private final AuthService auth;
    private final TenantRunner tenants;
    private final Mailer mailer;
    private final FolioProperties props;

    record StaffOption(UUID id, String name, String color, String role) {}
    record UserRow(UUID id, String name, String email, String roleCode, String roleName, UUID roleId, UUID clientId, String clientName, String jobTitle, String barNumber, BigDecimal hourlyRate, String color,
                   boolean active, boolean pending, boolean mfaEnabled, Instant lastLoginAt) {}
    record InviteRequest(@NotBlank(message = "Indique el nombre") String fullName, @NotBlank(message = "Indique el correo") @Email(message = "Correo no válido") String email, @NotNull(message = "Elija un rol") UUID roleId, UUID clientId,
                         String jobTitle, String barNumber, @DecimalMin(value = "0", message = "No puede ser negativa") BigDecimal hourlyRate) {}
    record MemberRequest(@NotNull(message = "Elija un rol") UUID roleId, String jobTitle, String barNumber, @DecimalMin(value = "0", message = "No puede ser negativa") BigDecimal hourlyRate,
                         @Pattern(regexp = "#[0-9a-fA-F]{6}", message = "Color no válido") String color, boolean active) {}
    record RoleRow(UUID id, String code, String name, String description, List<String> permissions, long members) {}
    record RolePermissions(@NotNull List<String> permissions) {}
    record SettingsRequest(@NotBlank(message = "Indique el nombre") String name, String legalName, String taxId, String address, String postalCode, String city, String province,
                           @NotBlank String regionCode, @NotBlank String timezone, String phone, String email, String iban,
                           @NotBlank String caseRefPattern, @NotEmpty(message = "Indique al menos un aviso") List<@Min(0) @Max(60) Integer> reminderDays, @Min(1) @Max(200) int documentMaxMb,
                           @DecimalMin("0") @DecimalMax("50") BigDecimal defaultIrpf, @Min(0) @Max(365) int invoiceDueDays, @Min(1) @Max(30) int retentionYears) {}
    record AuditRow(long id, UUID userId, String userName, String action, String entityType, UUID entityId, String summary, JsonNode changes, String origin, String ip, Instant at) {}

    /** Personal activo: se usa en todos los selectores de responsable. */
    @GetMapping("/staff")
    List<StaffOption> staff() {
        return db.list(StaffOption.class, "select u.id, u.full_name as name, m.color, r.code as role from memberships m join users u on u.id = m.user_id join roles r on r.id = m.role_id where m.active and m.client_id is null order by u.full_name");
    }

    @GetMapping("/users")
    @Can("users.manage")
    List<UserRow> users() {
        return db.list(UserRow.class, """
                select u.id, u.full_name as name, u.email, r.code role_code, r.name role_name, r.id role_id, m.client_id, c.display_name client_name, m.job_title, m.bar_number, m.hourly_rate, m.color, m.active,
                       u.password_hash is null pending, u.mfa_enabled, u.last_login_at
                from memberships m join users u on u.id = m.user_id join roles r on r.id = m.role_id left join clients c on c.id = m.client_id order by m.client_id is not null, u.full_name""");
    }

    /** Quien puede dar acceso al portal necesita este rol, sin ver el resto de la gestión de usuarios. */
    @GetMapping("/portal-role")
    @Can("clients.write")
    Map<String, UUID> portalRole() {
        return Map.of("portalRoleId", db.one(UUID.class, "select id from roles where code = 'CLIENTE'").orElseThrow(() -> ApiException.notFound("Rol")));
    }

    @PostMapping("/users/invite")
    @Transactional
    public Map<String, Object> invite(@Valid @RequestBody InviteRequest r) {
        RoleRow role = role(r.roleId);
        boolean portal = "CLIENTE".equals(role.code);
        // Quien lleva un asunto puede abrir el portal a su cliente; el personal solo lo gestiona administración.
        if (!portal) Auth.require("users.manage");
        else Auth.require("clients.write");
        if (portal != (r.clientId != null)) throw ApiException.field("clientId", portal ? "Elija el cliente que accederá al portal" : "Solo el rol Cliente se vincula a un cliente");
        if (!portal) requireNoEscalation(role.permissions);
        CurrentUser me = Auth.user();
        String mail = r.email.trim().toLowerCase(Locale.ROOT);
        record Existing(UUID id, boolean hasPassword) {}
        Existing user = tenants.asSystem(() -> {
            Optional<Existing> e = db.one(Existing.class, "select id, password_hash is not null has_password from users where lower(email) = :m", "m", mail);
            return e.orElseGet(() -> new Existing(db.insert("insert into users (email, full_name) values (:m, :n)", "m", mail, "n", r.fullName.trim()), false));
        });
        if (db.count("select count(*) from memberships where user_id = :u", "u", user.id) > 0) throw ApiException.field("email", "Esta persona ya tiene acceso al despacho");
        db.run("insert into memberships (user_id, role_id, client_id, job_title, bar_number, hourly_rate) values (:u, :r, :c, :j, :b, :h)", "u", user.id, "r", r.roleId, "c", r.clientId, "j", r.jobTitle, "b", r.barNumber, "h", r.hourlyRate);
        audit.log("INVITAR", "USUARIO", user.id, "Invitación a " + r.fullName + " como " + role.name);
        return sendInvitation(user.id, mail, r.fullName, user.hasPassword, me);
    }

    private Map<String, Object> sendInvitation(UUID user, String mail, String name, boolean hasPassword, CurrentUser me) {
        String link = hasPassword ? props.baseUrl() + "/acceso" : props.baseUrl() + "/activar?token=" + tenants.asSystem(() -> auth.issue("INVITACION", user, me.orgId(), 7 * 1440));
        String org = db.one(String.class, "select name from organizations where id = :o", "o", me.orgId()).orElse("");
        Mailer.Result res = mailer.send(mail, "Acceso a " + org, "Hola, " + name + ":\n\n" + org + " le ha dado acceso a su plataforma de gestión.\nAcceda aquí: " + link);
        // El enlace solo se muestra a quien invita cuando no hay correo real configurado.
        // Si la persona ya consta en otro despacho, ni siquiera entonces: el enlace abriría también esa cuenta.
        boolean elsewhere = tenants.asSystem(() -> db.count("select count(*) from memberships where user_id = :u and org_id <> :o", "u", user, "o", me.orgId())) > 0;
        if (res == Mailer.Result.SIMULADO && elsewhere) return Map.of("mode", "DEMO");
        return res == Mailer.Result.SIMULADO ? Map.of("mode", "DEMO", "link", link) : Map.of("mode", "REAL");
    }

    @PostMapping("/users/{id}/resend")
    @Can("users.manage")
    Map<String, Object> resend(@PathVariable UUID id) {
        UserRow u = users().stream().filter(x -> x.id.equals(id) && x.pending).findFirst().orElseThrow(() -> ApiException.notFound("Invitación pendiente"));
        return sendInvitation(u.id, u.email, u.name, false, Auth.user());
    }

    @PutMapping("/users/{id}")
    @Can("users.manage")
    @Transactional
    public void update(@PathVariable UUID id, @Valid @RequestBody MemberRequest r) {
        UserRow before = users().stream().filter(x -> x.id.equals(id)).findFirst().orElseThrow(() -> ApiException.notFound("Usuario"));
        RoleRow role = role(r.roleId);
        if (("CLIENTE".equals(role.code)) != (before.clientId != null)) throw ApiException.field("roleId", "Un acceso de portal no puede convertirse en personal, ni al revés");
        requireNoEscalation(role.permissions);
        if (id.equals(Access.me()) && (!r.active || !r.roleId.equals(before.roleId))) throw ApiException.invalid("No puede cambiar su propio rol ni desactivarse");
        db.run("update memberships set role_id = :r, job_title = :j, bar_number = :b, hourly_rate = :h, color = coalesce(:c, color), active = :a where user_id = :u", "r", r.roleId, "j", r.jobTitle, "b", r.barNumber, "h", r.hourlyRate, "c", r.color, "a", r.active, "u", id);
        if (!r.active) db.run("update sessions set revoked_at = now() where user_id = :u and revoked_at is null", "u", id);
        if (!r.active) db.run("update mcp_connections set revoked_at = now() where user_id = :u and revoked_at is null", "u", id);
        audit.log("CAMBIO_PERMISOS", "USUARIO", id, "Acceso de " + before.name + ": " + role.name + (r.active ? "" : " (desactivado)"), Map.of("rol", Map.of("antes", before.roleName, "despues", role.name), "activo", Map.of("antes", before.active, "despues", r.active)));
    }

    /** Nadie puede conceder permisos que no tiene. */
    private static void requireNoEscalation(List<String> granted) {
        if (!Auth.user().permissions().containsAll(granted)) throw ApiException.forbidden("No puede conceder permisos que usted no tiene");
    }

    private RoleRow role(UUID id) {
        return roles().stream().filter(x -> x.id.equals(id)).findFirst().orElseThrow(() -> ApiException.field("roleId", "Rol no válido"));
    }

    @GetMapping("/roles")
    @Can("users.manage")
    List<RoleRow> roles() {
        return db.list(RoleRow.class, "select r.id, r.code, r.name, r.description, array(select permission from role_permissions p where p.role_id = r.id order by 1) permissions, (select count(*) from memberships m where m.role_id = r.id and m.active) members from roles r order by array_position(array['ADMIN','ABOGADO','ADMINISTRACION','COLABORADOR','CLIENTE'], r.code), r.name");
    }

    @GetMapping("/permissions")
    @Can("users.manage")
    Map<String, String> permissions() {
        return Permissions.CATALOG;
    }

    @PutMapping("/roles/{id}/permissions")
    @Can("users.manage")
    @Transactional
    public void setPermissions(@PathVariable UUID id, @Valid @RequestBody RolePermissions r) {
        RoleRow role = role(id);
        if (role.code.equals("ADMIN") || role.code.equals("CLIENTE")) throw ApiException.invalid("Los permisos de este rol son fijos");
        if (!Permissions.CATALOG.keySet().containsAll(r.permissions)) throw ApiException.invalid("Hay permisos desconocidos");
        requireNoEscalation(r.permissions);
        db.run("delete from role_permissions where role_id = :r", "r", id);
        for (String p : r.permissions.stream().distinct().toList()) db.run("insert into role_permissions (role_id, permission) values (:r, :p)", "r", id, "p", p);
        audit.log("CAMBIO_PERMISOS", "ROL", id, "Permisos del rol " + role.name, Map.of("permisos", Map.of("antes", role.permissions, "despues", r.permissions)));
    }

    @GetMapping("/settings")
    Map<String, Object> settings() {
        return db.maps("select * from organizations where id = :o", "o", Auth.user().orgId()).getFirst();
    }

    @PutMapping("/settings")
    @Can("settings.manage")
    @Transactional
    public void saveSettings(@Valid @RequestBody SettingsRequest r) {
        if (!r.caseRefPattern.matches(".*\\{N{1,6}}.*")) throw ApiException.field("caseRefPattern", "Debe incluir un contador, por ejemplo {NNN}");
        if (!r.caseRefPattern.contains("{YYYY}") && !r.caseRefPattern.contains("{YY}")) throw ApiException.field("caseRefPattern", "Debe incluir el año: {YYYY} o {YY}");
        try {
            java.time.ZoneId.of(r.timezone);
        } catch (java.time.DateTimeException e) {
            throw ApiException.field("timezone", "Zona horaria no válida");
        }
        db.run("""
                update organizations set name = :name, legal_name = :legal, tax_id = :tax, address = :address, postal_code = :cp, city = :city, province = :prov, region_code = :region, timezone = :tz, phone = :phone, email = :email, iban = :iban,
                  case_ref_pattern = :pattern, reminder_days = :days::int[], document_max_mb = :mb, default_irpf = :irpf, invoice_due_days = :due, retention_years = :ret where id = :o""",
                "name", r.name, "legal", r.legalName, "tax", r.taxId, "address", r.address, "cp", r.postalCode, "city", r.city, "prov", r.province, "region", r.regionCode, "tz", r.timezone, "phone", r.phone, "email", r.email, "iban", r.iban,
                "pattern", r.caseRefPattern, "days", Db.array(r.reminderDays), "mb", r.documentMaxMb, "irpf", r.defaultIrpf, "due", r.invoiceDueDays, "ret", r.retentionYears, "o", Auth.user().orgId());
        audit.log("CONFIGURACION", "DESPACHO", Auth.user().orgId(), "Configuración del despacho actualizada");
    }

    @GetMapping("/audit")
    @Can("audit.read")
    Page<AuditRow> auditLog(@RequestParam(required = false) String entityType, @RequestParam(required = false) UUID entityId, @RequestParam(required = false) UUID userId, @RequestParam(required = false) String action,
                            @RequestParam(required = false) String origin, @RequestParam(required = false) LocalDate from, @RequestParam(required = false) LocalDate to, @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "50") int size) {
        return db.query("*", "audit_log a").eq("a.entity_type = :t", "t", entityType).eq("a.entity_id = :e", "e", entityId).eq("a.user_id = :u", "u", userId).eq("a.action = :ac", "ac", action).eq("a.origin = :og", "og", origin)
                .eq("a.at >= :f", "f", from).eq("a.at < :to::date + 1", "to", to).order(null, Map.of(), "a.at desc, a.id desc").page(AuditRow.class, page, size);
    }

    @GetMapping("/access-log")
    @Can("audit.read")
    List<Map<String, Object>> accessLog() {
        return db.maps("select id, email, event, success, ip, user_agent, at from access_log order by at desc limit 200");
    }
}
