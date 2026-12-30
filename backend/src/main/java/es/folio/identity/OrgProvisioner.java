package es.folio.identity;

import es.folio.common.Db;
import es.folio.common.FolioProperties;
import es.folio.common.Json;
import es.folio.common.Mailer;
import es.folio.security.Permissions;
import es.folio.tenant.TenantRunner;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

/** Alta de un despacho con su configuración inicial: roles, áreas, estados, plantillas y automatizaciones. */
@Slf4j
@Service
@RequiredArgsConstructor
public class OrgProvisioner {
    private final Db db;
    private final TenantRunner tenants;
    private final AuthService auth;
    private final Mailer mailer;
    private final FolioProperties props;
    @Value("${BOOTSTRAP_ORG_NAME:}")
    private String bootstrapOrg;
    @Value("${BOOTSTRAP_ADMIN_EMAIL:}")
    private String bootstrapEmail;

    private static final String[][] AREAS = {{"Civil", "#3b6ea8"}, {"Penal", "#9b3d4a"}, {"Laboral", "#b0762b"}, {"Familia", "#8a5a9e"}, {"Mercantil", "#2f7d6d"}, {"Administrativo", "#5b6b7f"},
            {"Contencioso-administrativo", "#475a74"}, {"Extranjería", "#2c8aa6"}, {"Fiscal", "#6d7a2f"}, {"Reclamaciones", "#a8573b"}, {"Protección de datos", "#4b5fb0"}};
    private static final String[][] STATUSES = {{"Consulta inicial", "PREVIO"}, {"Pendiente de aceptación", "PREVIO"}, {"Presupuesto enviado", "PREVIO"}, {"Abierto", "ABIERTO"}, {"En preparación", "ABIERTO"}, {"Presentado", "ABIERTO"},
            {"En tramitación", "ABIERTO"}, {"Pendiente de resolución", "ABIERTO"}, {"Resuelto", "CERRADO"}, {"Archivado", "CERRADO"}, {"Cerrado", "CERRADO"}};

    static final String ENGAGEMENT = """
            HOJA DE ENCARGO PROFESIONAL

            En {{despacho.ciudad}}, a {{fecha}}

            REUNIDOS
            De una parte, {{despacho.razon}}, con NIF {{despacho.nif}} y domicilio en {{despacho.direccion}} (en adelante, el despacho).
            De otra, {{cliente.nombre}}, con NIF {{cliente.nif}} y domicilio en {{cliente.direccion}} (en adelante, el cliente).

            1. OBJETO DEL ENCARGO
            {{encargo.objeto}}

            2. HONORARIOS
            {{encargo.conceptos}}
            Total: {{encargo.total}}
            Forma de pago: {{encargo.pago}}

            3. CONDICIONES
            {{encargo.condiciones}}
            Los suplidos (tasas, aranceles, procurador, peritos) no están incluidos salvo indicación expresa.

            4. PROTECCIÓN DE DATOS Y SECRETO PROFESIONAL
            El despacho tratará los datos del cliente para prestar el servicio encargado y cumplir sus obligaciones legales. El cliente puede ejercer sus derechos dirigiéndose al despacho.

            Revise este texto antes de firmarlo: es una plantilla editable y no sustituye el criterio del profesional.
            """;

    public UUID create(String name, String city, String region) {
        UUID org = tenants.asSystem(() -> db.insert("insert into organizations (name, legal_name, city, region_code) values (:n, :n, :c, :r)", "n", name, "c", city, "r", region));
        tenants.runInOrg(org, null, () -> {
            for (Permissions.RoleDef r : Permissions.ROLES) {
                UUID id = db.insert("insert into roles (code, name, description) values (:c, :n, :d)", "c", r.code(), "n", r.name(), "d", r.description());
                r.permissions().forEach(p -> db.run("insert into role_permissions (role_id, permission) values (:r, :p)", "r", id, "p", p));
            }
            int i = 0;
            for (String[] a : AREAS) db.run("insert into practice_areas (name, color, position) values (:n, :c, :p)", "n", a[0], "c", a[1], "p", i++);
            i = 0;
            for (String[] s : STATUSES) db.run("insert into case_statuses (name, category, position) values (:n, :c, :p)", "n", s[0], "c", s[1], "p", i++);
            template("HOJA_ENCARGO", "Hoja de encargo", ENGAGEMENT);
            template("COMUNICACION", "Comunicación al cliente", "Estimado/a {{cliente.nombre}}:\n\nLe informamos sobre su asunto {{expediente.referencia}} ({{expediente.titulo}}).\n\n{{contenido}}\n\nQuedamos a su disposición.\n\n{{abogado.nombre}}\n{{despacho.razon}}");
            template("REQUERIMIENTO", "Requerimiento extrajudicial", "{{despacho.ciudad}}, a {{fecha}}\n\nA la atención de {{contrario.nombre}}\n\nEn nombre de {{cliente.nombre}}, le dirigimos el presente requerimiento en relación con: {{expediente.titulo}}.\n\n{{contenido}}\n\nAtentamente,\n{{abogado.nombre}}");
            template("ESCRITO_TRAMITE", "Escrito de trámite", "{{expediente.organo}}\nAutos: {{expediente.autos}}\n\nAL ÓRGANO JUDICIAL\n\nD./D.ª [PROCURADOR/A], en nombre de {{cliente.nombre}}, según consta acreditado en autos, comparezco y DIGO:\n\n{{contenido}}\n\nPor lo expuesto,\nSUPLICO que tenga por presentado este escrito y acuerde conforme a lo solicitado.\n\nEn {{despacho.ciudad}}, a {{fecha}}.\n\nFdo.: {{abogado.nombre}}");
            template("INFORME", "Informe de situación", "INFORME DE SITUACIÓN\nExpediente {{expediente.referencia}}: {{expediente.titulo}}\nFecha: {{fecha}}\n\n{{contenido}}\n\n{{abogado.nombre}}");
            rule("Revisión documental de cliente nuevo", "CLIENTE_CREADO", List.of(Map.of("type", "CREAR_TAREA", "title", "Revisar documentación e información de privacidad de {{name}}", "priority", "MEDIA", "dueInDays", 5)));
            rule("Primeros pasos del expediente", "EXPEDIENTE_ABIERTO", List.of(Map.of("type", "CREAR_TAREA", "title", "Recopilar documentación de {{name}}", "priority", "ALTA", "dueInDays", 3), Map.of("type", "CREAR_TAREA", "title", "Enviar hoja de encargo de {{name}}", "priority", "ALTA", "dueInDays", 5)));
            rule("Revisar notificación recibida", "NOTIFICACION_IMPORTADA", List.of(Map.of("type", "CREAR_TAREA", "title", "Revisar notificación: {{name}}", "priority", "URGENTE", "dueInDays", 0)));
            rule("Aviso de plazo próximo", "PLAZO_PROXIMO", List.of(Map.of("type", "NOTIFICAR", "title", "Plazo próximo: {{name}} vence el {{dueOn}}")));
            rule("Preparar hoja de encargo", "PRESUPUESTO_ACEPTADO", List.of(Map.of("type", "PREPARAR_HOJA_ENCARGO")));
            rule("Proponer recordatorio de cobro", "FACTURA_VENCIDA", List.of(Map.of("type", "BORRADOR_RECORDATORIO"), Map.of("type", "NOTIFICAR", "title", "Factura {{name}} vencida: hay un recordatorio preparado para revisar")));
            rule("Comprobaciones de cierre", "EXPEDIENTE_CERRADO", List.of(Map.of("type", "CREAR_TAREA", "title", "Cierre de {{name}}: facturación, devolución de originales y saldo de provisiones", "priority", "MEDIA", "dueInDays", 7)));
        });
        return org;
    }

    private void template(String kind, String name, String body) {
        db.run("insert into document_templates (kind, name, body) values (:k, :n, :b)", "k", kind, "n", name, "b", body);
    }

    private void rule(String name, String event, List<Map<String, Object>> actions) {
        db.run("insert into automation_rules (name, event, actions) values (:n, :e, :a::jsonb)", "n", name, "e", event, "a", Json.write(actions));
    }

    public UUID role(UUID org, String code) {
        return tenants.inOrg(org, null, () -> db.one(UUID.class, "select id from roles where code = :c", "c", code).orElseThrow());
    }

    private record Pending(UUID userId, UUID orgId) {}

    /**
     * Primer arranque en producción: crea el despacho y envía la activación a su administrador. Si el correo falla, la aplicación
     * sigue en marcha y lo reintenta en cada arranque, hasta que la cuenta se active. Un enlace aún válido no se sustituye.
     */
    @EventListener(ApplicationReadyEvent.class)
    void bootstrap() {
        if (bootstrapOrg.isBlank() || bootstrapEmail.isBlank()) return;
        String mail = bootstrapEmail.trim().toLowerCase(Locale.ROOT);
        if (tenants.asSystem(() -> db.count("select count(*) from organizations")) == 0) {
            UUID org = create(bootstrapOrg, null, "MD");
            UUID user = tenants.asSystem(() -> db.insert("insert into users (email, full_name) values (:m, 'Administrador')", "m", mail));
            UUID role = role(org, "ADMIN");
            tenants.runInOrg(org, user, () -> db.run("insert into memberships (user_id, role_id) values (:u, :r)", "u", user, "r", role));
            log.info("Despacho inicial creado");
        }
        Pending p = tenants.asSystem(() -> db.one(Pending.class, """
                select u.id as user_id, m.org_id from users u join memberships m on m.user_id = u.id
                where lower(u.email) = :m and u.password_hash is null and m.active
                  and not exists (select 1 from auth_tokens t where t.user_id = u.id and t.used_at is null and t.expires_at > now())
                order by m.created_at limit 1""", "m", mail)).orElse(null);
        if (p == null) return;
        String token = tenants.asSystem(() -> auth.issue("INVITACION", p.userId, p.orgId, 1440));
        try {
            mailer.send(mail, "Active su cuenta de Folio", "Active la cuenta de administración aquí: " + props.baseUrl() + "/activar?token=" + token);
            log.info("Enviada la activación al administrador inicial");
        } catch (RuntimeException e) {
            tenants.asSystem(() -> db.run("delete from auth_tokens where user_id = :u and used_at is null", "u", p.userId));
            log.error("No se pudo enviar la activación al administrador inicial. Revise el correo y reinicie para repetirlo: {}", e.getClass().getSimpleName());
        }
    }
}
