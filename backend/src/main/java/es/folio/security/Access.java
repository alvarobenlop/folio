package es.folio.security;

import es.folio.common.ApiException;
import es.folio.common.Db;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Autorización por recurso. Los fragmentos SQL se aplican tanto a listados como a comprobaciones
 * puntuales, para que exista una única definición de «expediente accesible».
 */
@Component
@RequiredArgsConstructor
public class Access {
    public static final String ADMIN_CATEGORIES = "('FACTURA','PRESUPUESTO','CONTRATO','PODER','DOC_CLIENTE')";
    private final Db db;

    /** Condición sobre un alias de cases. Requiere el parámetro :me */
    public static String caseScope(String c) {
        return Auth.can("cases.read_all") ? "(:me::uuid is not null)"
                : "(" + c + ".responsible_id = :me or exists (select 1 from case_lawyers acl where acl.case_id = " + c + ".id and acl.user_id = :me))";
    }

    /** Condición para registros con case_id opcional: sin expediente solo los ve quien accede a todo o su autor. */
    public static String optionalCaseScope(String t, String ownerColumn) {
        if (Auth.can("cases.read_all")) return "(:me::uuid is not null)";
        return "((" + t + ".case_id is null and " + t + "." + ownerColumn + " = :me) or exists (select 1 from cases sc where sc.id = " + t + ".case_id and sc.deleted_at is null and " + caseScope("sc") + "))";
    }

    public static String clientScope(String c) {
        return Auth.can("clients.read_all") ? "(:me::uuid is not null)"
                : "exists (select 1 from cases sc where sc.client_id = " + c + ".id and sc.deleted_at is null and " + caseScope("sc") + ")";
    }

    /** Documentos: expediente accesible, categoría permitida y, si es restringido, lista expresa de personas. */
    public static String documentScope(String d) {
        CurrentUser u = Auth.user();
        StringBuilder s = new StringBuilder("(").append(d).append(".created_by = :me or (");
        s.append(d).append(".case_id is null and ").append(d).append(".client_id is null and ").append(u.has("cases.read_all"));
        s.append(") or (").append(d).append(".case_id is null and exists (select 1 from clients dc where dc.id = ").append(d).append(".client_id and ").append(clientScope("dc")).append("))");
        s.append(" or exists (select 1 from cases dk where dk.id = ").append(d).append(".case_id and dk.deleted_at is null and ").append(caseScope("dk")).append("))");
        if (!u.has("cases.content")) s.append(" and ").append(d).append(".category in ").append(ADMIN_CATEGORIES);
        s.append(" and (").append(d).append(".visibility <> 'RESTRINGIDO' or ").append(d).append(".created_by = :me or ").append("ADMIN".equals(u.roleCode()))
         .append(" or exists (select 1 from document_permissions dp where dp.document_id = ").append(d).append(".id and dp.user_id = :me))");
        return s.toString();
    }

    public void requireCase(UUID id) {
        Auth.require("cases.read");
        if (id == null || db.count("select count(*) from cases c where c.id = :id and c.deleted_at is null and " + caseScope("c"), "id", id, "me", me()) == 0) throw ApiException.notFound("Expediente");
    }

    public void requireCaseContent(UUID id) {
        Auth.require("cases.content");
        requireCase(id);
    }

    public void requireClient(UUID id) {
        Auth.require("clients.read");
        if (id == null || db.count("select count(*) from clients c where c.id = :id and c.deleted_at is null and " + clientScope("c"), "id", id, "me", me()) == 0) throw ApiException.notFound("Cliente");
    }

    public void requireDocument(UUID id) {
        Auth.require("documents.read");
        if (id == null || db.count("select count(*) from documents d where d.id = :id and d.deleted_at is null and " + documentScope("d"), "id", id, "me", me()) == 0) throw ApiException.notFound("Documento");
    }

    /** El responsable elegido debe ser personal activo del despacho. */
    public void requireStaff(UUID userId, String field) {
        if (userId != null && db.count("select count(*) from memberships where user_id = :u and active and client_id is null", "u", userId) == 0) {
            throw new ApiException(org.springframework.http.HttpStatus.UNPROCESSABLE_CONTENT, "NO_VALIDO", "La persona elegida no pertenece al despacho o está inactiva", Map.of(field, "Persona no válida"));
        }
    }

    public static UUID me() {
        return Auth.user().userId();
    }
}
