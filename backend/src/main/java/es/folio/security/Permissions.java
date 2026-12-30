package es.folio.security;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/** Catálogo de permisos y asignación inicial por rol. Cada despacho puede ajustarla. */
public final class Permissions {
    private Permissions() {}

    public static final Map<String, String> CATALOG;

    static {
        Map<String, String> all = new LinkedHashMap<>();
        String[][] c = {
            {"clients.read", "Ver clientes de sus expedientes"}, {"clients.read_all", "Ver todos los clientes"}, {"clients.write", "Crear y editar clientes"}, {"clients.delete", "Eliminar clientes"},
            {"leads.manage", "Gestionar potenciales clientes"}, {"conflicts.decide", "Resolver conflictos de intereses"},
            {"cases.read", "Ver expedientes asignados"}, {"cases.read_all", "Ver todos los expedientes"}, {"cases.content", "Ver bitácora y documentación jurídica"},
            {"cases.write", "Crear y editar expedientes"}, {"cases.delete", "Eliminar expedientes"},
            {"documents.read", "Ver documentos"}, {"documents.write", "Subir y editar documentos"}, {"documents.share", "Compartir documentos con el cliente"}, {"documents.delete", "Eliminar documentos"},
            {"deadlines.read", "Ver plazos"}, {"deadlines.write", "Proponer plazos"}, {"deadlines.confirm", "Confirmar plazos"},
            {"calendar.use", "Usar la agenda"}, {"tasks.use", "Usar tareas"}, {"communications.use", "Gestionar comunicaciones"},
            {"billing.read", "Ver economía"}, {"billing.write", "Crear presupuestos, facturas y cobros"}, {"billing.issue", "Emitir facturas"}, {"time.write", "Registrar horas"},
            {"reports.read", "Ver informes de actividad"}, {"reports.economic", "Ver informes económicos"},
            {"ai.use", "Usar el asistente de IA"}, {"mcp.use", "Conectar clientes de IA (MCP)"},
            {"automations.manage", "Gestionar automatizaciones"}, {"imports.manage", "Importar datos"}, {"exports.run", "Exportar datos"},
            {"trash.manage", "Recuperar elementos eliminados"}, {"trash.purge", "Eliminar definitivamente"},
            {"audit.read", "Consultar la auditoría"}, {"users.manage", "Gestionar usuarios y roles"}, {"settings.manage", "Configurar el despacho"}, {"integrations.manage", "Gestionar integraciones"},
        };
        for (String[] p : c) all.put(p[0], p[1]);
        CATALOG = java.util.Collections.unmodifiableMap(all);
    }

    public record RoleDef(String code, String name, String description, Set<String> permissions) {}

    public static final List<RoleDef> ROLES = List.of(
        new RoleDef("ADMIN", "Socio / Administrador", "Acceso global al despacho", new TreeSet<>(CATALOG.keySet())),
        new RoleDef("ABOGADO", "Abogado", "Clientes y expedientes asignados", Set.of(
            "clients.read", "clients.read_all", "clients.write", "leads.manage", "conflicts.decide", "cases.read", "cases.content", "cases.write",
            "documents.read", "documents.write", "documents.share", "documents.delete", "deadlines.read", "deadlines.write", "deadlines.confirm",
            "calendar.use", "tasks.use", "communications.use", "billing.read", "billing.write", "billing.issue", "time.write", "reports.read", "ai.use", "mcp.use", "trash.manage")),
        new RoleDef("ADMINISTRACION", "Administración", "Gestión administrativa y económica", Set.of(
            "clients.read", "clients.read_all", "clients.write", "leads.manage", "cases.read", "cases.read_all", "documents.read", "documents.write",
            "calendar.use", "tasks.use", "billing.read", "billing.write", "billing.issue", "reports.read", "reports.economic", "imports.manage")),
        new RoleDef("COLABORADOR", "Colaborador / Becario", "Expedientes y tareas asignadas", Set.of(
            "clients.read", "cases.read", "cases.content", "documents.read", "documents.write", "deadlines.read", "deadlines.write", "calendar.use", "tasks.use", "time.write", "ai.use")),
        new RoleDef("CLIENTE", "Cliente", "Portal privado", Set.of()));
}
