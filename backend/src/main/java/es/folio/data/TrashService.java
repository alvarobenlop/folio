package es.folio.data;

import es.folio.audit.Audit;
import es.folio.common.ApiException;
import es.folio.common.Db;
import es.folio.documents.Storage;
import es.folio.security.Access;
import es.folio.security.Auth;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** Papelera común. Borrar del todo exige un permiso aparte y respeta el plazo de conservación del despacho. */
@Service
@RequiredArgsConstructor
public class TrashService {
    private final Db db;
    private final Audit audit;
    private final Storage storage;

    public record Item(String type, UUID id, String name, String detail, Instant deletedAt, String deletedByName) {}
    private record Kind(String table, String label, String name, String detail, String scope) {}

    private static final Map<String, Kind> KINDS = new LinkedHashMap<>();

    static {
        KINDS.put("CLIENTE", new Kind("clients", "Cliente", "x.display_name", "x.tax_id", "client"));
        KINDS.put("EXPEDIENTE", new Kind("cases", "Expediente", "x.reference || ': ' || x.title", "(select display_name from clients where id = x.client_id)", "case"));
        KINDS.put("DOCUMENTO", new Kind("documents", "Documento", "x.name", "(select reference from cases where id = x.case_id)", "document"));
        KINDS.put("CONTACTO", new Kind("contacts", "Contacto", "x.name", "(select display_name from clients where id = x.client_id)", "own"));
        KINDS.put("POTENCIAL", new Kind("leads", "Potencial cliente", "x.name", "x.matter", "all"));
        KINDS.put("TAREA", new Kind("tasks", "Tarea", "x.title", "(select reference from cases where id = x.case_id)", "optional"));
        KINDS.put("PLAZO", new Kind("deadlines", "Plazo", "x.title", "(select reference from cases where id = x.case_id)", "optional"));
        KINDS.put("CITA", new Kind("appointments", "Cita", "x.title", "to_char(x.starts_at at time zone 'Europe/Madrid', 'DD/MM/YYYY HH24:MI')", "optional"));
        KINDS.put("ACTUACION", new Kind("case_activities", "Actuación", "x.title", "(select reference from cases where id = x.case_id)", "optional"));
        KINDS.put("PRESUPUESTO", new Kind("budgets", "Presupuesto", "x.number || ': ' || x.title", "(select display_name from clients where id = x.client_id)", "optional"));
        KINDS.put("GASTO", new Kind("expenses", "Gasto", "x.description", "(select reference from cases where id = x.case_id)", "optional"));
        KINDS.put("HORAS", new Kind("time_entries", "Horas", "x.activity_type || ', ' || x.minutes || ' min'", "(select reference from cases where id = x.case_id)", "optional"));
    }

    private static String scope(Kind k) {
        return switch (k.scope) {
            case "client" -> Auth.can("clients.read_all") ? "(:me::uuid is not null)" : "x.deleted_by = :me";
            case "case" -> Access.caseScope("x");
            case "document" -> Access.documentScope("x");
            case "all" -> Auth.can("leads.manage") ? "(:me::uuid is not null)" : "x.deleted_by = :me";
            case "own" -> Auth.can("clients.read_all") ? "(:me::uuid is not null)" : "x.deleted_by = :me";
            default -> Auth.can("cases.read_all") ? "(:me::uuid is not null)" : "(x.deleted_by = :me or exists (select 1 from cases sc where sc.id = x.case_id and " + Access.caseScope("sc") + "))";
        };
    }

    public List<Item> list(String type) {
        Auth.require("trash.manage");
        List<Item> out = new ArrayList<>();
        KINDS.forEach((code, k) -> {
            if (type == null || type.isBlank() || type.equals(code)) out.addAll(db.list(Item.class, "select '" + code + "' as type, x.id, " + k.name + " as name, " + k.detail + " detail, x.deleted_at, (select full_name from users where id = x.deleted_by) deleted_by_name from " + k.table + " x where x.deleted_at is not null and " + scope(k) + " order by x.deleted_at desc limit 200", "me", Access.me()));
        });
        out.sort(Comparator.comparing(Item::deletedAt).reversed());
        return out;
    }

    private Kind kind(String type) {
        Kind k = KINDS.get(type);
        if (k == null) throw ApiException.notFound("Tipo de elemento");
        return k;
    }

    private Item find(String type, UUID id) {
        Kind k = kind(type);
        return db.one(Item.class, "select '" + type + "' as type, x.id, " + k.name + " as name, null::text detail, x.deleted_at, null::text deleted_by_name from " + k.table + " x where x.id = :id and x.deleted_at is not null and " + scope(k), "id", id, "me", Access.me()).orElseThrow(() -> ApiException.notFound("Elemento"));
    }

    @Transactional
    public void restore(String type, UUID id) {
        Auth.require("trash.manage");
        Item i = find(type, id);
        if (type.equals("EXPEDIENTE") && db.count("select count(*) from cases k join clients c on c.id = k.client_id where k.id = :id and c.deleted_at is not null", "id", id) > 0) throw ApiException.conflict("Recupere antes a su cliente");
        if (List.of("DOCUMENTO", "TAREA", "PLAZO", "CITA", "ACTUACION", "PRESUPUESTO", "GASTO", "HORAS").contains(type) && db.count("select count(*) from " + kind(type).table + " x join cases k on k.id = x.case_id where x.id = :id and k.deleted_at is not null", "id", id) > 0) throw ApiException.conflict("Recupere antes su expediente");
        try {
            db.run("update " + kind(type).table + " set deleted_at = null, deleted_by = null where id = :id", "id", id);
        } catch (DataIntegrityViolationException e) {
            throw ApiException.conflict("Ya existe otro registro activo con los mismos datos");
        }
        audit.log("RECUPERAR", type, id, i.name + " recuperado de la papelera");
    }

    record Retention(int retentionYears) {}

    /** Borrado definitivo. confirmation debe repetir el nombre del elemento. */
    @Transactional
    public void purge(String type, UUID id, String confirmation) {
        Auth.require("trash.purge");
        Item i = find(type, id);
        if (confirmation == null || !confirmation.trim().equals(i.name)) throw ApiException.field("confirmation", "Escriba exactamente: " + i.name);
        int years = db.one(Retention.class, "select retention_years from organizations where id = :o", "o", Auth.user().orgId()).orElseThrow().retentionYears;
        List<String> files = new ArrayList<>();
        switch (type) {
            case "EXPEDIENTE" -> purgeCase(id, years, files);
            case "CLIENTE" -> {
                if (db.count("select (select count(*) from cases where client_id = :id) + (select count(*) from invoices where client_id = :id) + (select count(*) from budgets where client_id = :id)", "id", id) > 0) throw ApiException.conflict("Tiene expedientes o registros económicos que hay que conservar");
                docs("client_id = :id", id, files);
                db.run("delete from messages where thread_id in (select id from communication_threads where client_id = :id)", "id", id);
                for (String t : List.of("communication_threads", "tasks", "appointments", "contacts")) db.run("delete from " + t + " where client_id = :id", "id", id);
                db.run("update leads set client_id = null where client_id = :id", "id", id);
                db.run("update conflict_checks set client_id = null where client_id = :id", "id", id);
                if (db.count("select count(*) from memberships where client_id = :id", "id", id) > 0) {
                    db.run("update sessions set revoked_at = now() where user_id in (select user_id from memberships where client_id = :id) and revoked_at is null", "id", id);
                    db.run("delete from memberships where client_id = :id", "id", id);
                }
            }
            case "DOCUMENTO" -> docs("id = :id", id, files);
            case "PRESUPUESTO" -> {
                if (db.count("select count(*) from budgets where id = :id and status = 'ACEPTADO'", "id", id) > 0) throw ApiException.conflict("Un presupuesto aceptado debe conservarse");
            }
            default -> { }
        }
        try {
            if (!type.equals("DOCUMENTO")) db.run("delete from " + kind(type).table + " where id = :id", "id", id);
        } catch (DataIntegrityViolationException e) {
            throw ApiException.conflict("Está relacionado con otros registros que hay que conservar");
        }
        audit.log("ELIMINAR_DEFINITIVO", type, id, "Eliminado de forma definitiva: " + kind(type).label);
        // Los archivos se borran solo si la base de datos ha confirmado.
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                files.forEach(storage::delete);
            }
        });
    }

    private void docs(String where, UUID id, List<String> files) {
        files.addAll(db.list(String.class, "select v.storage_key from document_versions v where v.document_id in (select id from documents where " + where + ")", "id", id));
        String in = " in (select id from documents where " + where + ")";
        db.run("update ai_drafts set document_id = null where document_id" + in, "id", id);
        db.run("update expenses set document_id = null where document_id" + in, "id", id);
        db.run("update deadlines set source_document_id = null where source_document_id" + in, "id", id);
        db.run("delete from court_notices where document_id" + in, "id", id);
        db.run("delete from documents where " + where, "id", id);
    }

    private void purgeCase(UUID id, int years, List<String> files) {
        LocalDate closed = db.one(LocalDate.class, "select closed_on from cases where id = :id and closed_on is not null", "id", id).orElse(null);
        boolean worked = db.count("select (select count(*) from case_activities where case_id = :id) + (select count(*) from documents where case_id = :id)", "id", id) > 0;
        if (worked && (closed == null || closed.plusYears(years).isAfter(LocalDate.now()))) throw ApiException.conflict("El despacho conserva los expedientes " + years + " años desde su cierre. Este todavía no ha cumplido el plazo");
        if (db.count("select (select count(*) from invoices where case_id = :id) + (select count(*) from retainers where case_id = :id) + (select count(*) from budgets where case_id = :id) + (select count(*) from time_entries where case_id = :id and invoice_id is not null)", "id", id) > 0) throw ApiException.conflict("Tiene registros económicos que hay que conservar");
        docs("case_id = :id", id, files);
        for (String t : List.of("ai_drafts", "ai_conversations", "anonymization_mappings", "tasks", "deadlines", "appointments", "expenses", "time_entries", "case_activities", "case_parties", "case_status_history", "recurring_fees")) db.run("delete from " + t + " where case_id = :id", "id", id);
        db.run("delete from messages where thread_id in (select id from communication_threads where case_id = :id)", "id", id);
        db.run("delete from communication_threads where case_id = :id", "id", id);
        db.run("update conflict_checks set case_id = null where case_id = :id", "id", id);
        db.run("update court_notices set case_id = null, suggested_case_id = null where case_id = :id or suggested_case_id = :id", "id", id);
    }
}
