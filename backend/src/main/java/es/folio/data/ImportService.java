package es.folio.data;

import es.folio.audit.Audit;
import es.folio.cases.CaseService;
import es.folio.common.ApiException;
import es.folio.common.Db;
import es.folio.common.Json;
import es.folio.common.TaxId;
import es.folio.crm.ClientService;
import es.folio.security.Access;
import es.folio.security.Auth;
import java.io.IOException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;

/** Importación en cuatro pasos: subir, relacionar columnas, revisar y confirmar. Se puede deshacer. */
@Service
@RequiredArgsConstructor
public class ImportService {
    static final int MAX_ROWS = 5000;
    private final Db db;
    private final ClientService clients;
    private final CaseService cases;
    private final Audit audit;
    private final TransactionTemplate tx;

    public record Field(String key, String label, boolean required, List<String> aliases) {}
    public record Job(UUID id, String entity, String fileName, List<String> headers, JsonNode mapping, String status, int total, int valid, int invalid, int duplicates, int imported, String createdByName, Instant createdAt, Instant finishedAt) {}
    public record Row(int rowNo, JsonNode data, List<String> errors, boolean duplicate, UUID entityId) {}

    private static Field f(String key, String label, boolean required, String... aliases) {
        return new Field(key, label, required, List.of(aliases));
    }

    static final Map<String, List<Field>> FIELDS = Map.of(
            "CLIENTES", List.of(f("tipo", "Tipo (física, jurídica o autónomo)", false, "tipo", "tipo cliente"), f("nombre", "Nombre o razón social", true, "nombre", "razon social", "cliente", "denominacion"), f("apellidos", "Apellidos", false, "apellidos"), f("nif", "NIF, NIE o CIF", false, "nif", "dni", "cif", "nie", "documento"),
                    f("correo", "Correo", false, "correo", "email", "e-mail", "mail"), f("telefono", "Teléfono", false, "telefono", "movil", "tlf"), f("direccion", "Dirección", false, "direccion", "domicilio"), f("cp", "Código postal", false, "cp", "codigo postal"), f("ciudad", "Ciudad", false, "ciudad", "poblacion", "localidad", "municipio"),
                    f("provincia", "Provincia", false, "provincia"), f("alta", "Fecha de alta", false, "alta", "fecha alta", "fecha de alta"), f("origen", "Origen", false, "origen", "procedencia"), f("notas", "Notas", false, "notas", "observaciones", "comentarios")),
            "CONTACTOS", List.of(f("nombre", "Nombre", true, "nombre", "contacto"), f("cliente", "Cliente (NIF o nombre)", false, "cliente", "nif cliente"), f("tipo", "Tipo de contacto", false, "tipo"), f("nif", "NIF", false, "nif", "dni"), f("correo", "Correo", false, "correo", "email"), f("telefono", "Teléfono", false, "telefono", "movil"),
                    f("empresa", "Empresa", false, "empresa"), f("cargo", "Cargo", false, "cargo", "puesto"), f("notas", "Notas", false, "notas", "observaciones")),
            "EXPEDIENTES", List.of(f("asunto", "Asunto", true, "asunto", "titulo", "descripcion corta"), f("cliente", "Cliente (NIF o nombre)", true, "cliente", "nif cliente", "nif"), f("area", "Área", true, "area", "materia", "especialidad"), f("referencia", "Referencia de origen", false, "referencia", "expediente", "numero", "num"),
                    f("responsable", "Responsable (correo o nombre)", false, "responsable", "abogado", "letrado"), f("estado", "Estado", false, "estado"), f("apertura", "Fecha de apertura", false, "apertura", "fecha apertura", "fecha"), f("procedimiento", "Procedimiento", false, "procedimiento"),
                    f("organo", "Órgano judicial", false, "organo", "juzgado", "tribunal"), f("autos", "Número de autos", false, "autos", "numero autos", "n autos"), f("nig", "NIG", false, "nig"), f("contrario", "Parte contraria", false, "contrario", "parte contraria", "demandado"), f("notas", "Descripción", false, "descripcion", "notas", "observaciones")));

    private static String plain(String s) {
        return java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase().replaceAll("[^a-z0-9-]+", " ").trim();
    }

    // ---------- 1. Subir ----------
    @Transactional
    public UUID upload(String entity, String name, byte[] content) throws IOException {
        List<Field> fields = FIELDS.get(entity);
        if (fields == null) throw ApiException.field("entity", "Elija qué quiere importar");
        List<List<String>> rows = Tables.read(name, content, MAX_ROWS);
        if (rows.size() < 2) throw ApiException.field("file", "El archivo no tiene filas de datos");
        List<String> headers = new ArrayList<>();
        for (String h : rows.getFirst()) headers.add(h.isBlank() ? "Columna " + (headers.size() + 1) : headers.contains(h) ? h + " (" + (headers.size() + 1) + ")" : h);
        Map<String, String> guess = new LinkedHashMap<>();
        Set<String> used = new HashSet<>();
        for (Field f : fields) for (String a : f.aliases) {
            String h = headers.stream().filter(x -> !used.contains(x) && plain(x).equals(a)).findFirst().orElse(null);
            if (h != null) {
                guess.put(f.key, h);
                used.add(h);
                break;
            }
        }
        UUID id = db.insert("insert into import_jobs (entity, file_name, headers, mapping, total) values (:e, :f, :h::text[], :m::jsonb, :t)", "e", entity, "f", es.folio.documents.FileTypes.safeName(name), "h", Db.array(headers), "m", Json.write(guess), "t", rows.size() - 1);
        List<Map<String, Object>> batch = new ArrayList<>();
        for (int i = 1; i < rows.size(); i++) {
            Map<String, String> d = new LinkedHashMap<>();
            for (int c = 0; c < headers.size(); c++) d.put(headers.get(c), c < rows.get(i).size() ? rows.get(i).get(c) : "");
            batch.add(Db.p("j", id, "n", i + 1, "d", Json.write(d)));
        }
        db.batch("insert into import_rows (job_id, row_no, data) values (:j, :n, :d::jsonb)", batch);
        audit.log("IMPORTAR", "IMPORTACION", id, "Archivo " + name + " cargado: " + (rows.size() - 1) + " filas");
        return id;
    }

    private static final String JOB = "select j.id, j.entity, j.file_name, j.headers, j.mapping, j.status, j.total, j.valid, j.invalid, j.duplicates, j.imported, u.full_name created_by_name, j.created_at, j.finished_at from import_jobs j left join users u on u.id = j.created_by ";

    public List<Job> list() {
        return db.list(Job.class, JOB + "order by j.created_at desc limit 50");
    }

    public Job get(UUID id) {
        return db.one(Job.class, JOB + "where j.id = :id", "id", id).orElseThrow(() -> ApiException.notFound("Importación"));
    }

    public List<Row> rows(UUID id, String filter, int limit) {
        get(id);
        String w = switch (filter == null ? "" : filter) {
            case "errores" -> " and cardinality(errors) > 0";
            case "duplicados" -> " and duplicate";
            case "validas" -> " and cardinality(errors) = 0 and not duplicate";
            default -> "";
        };
        return db.list(Row.class, "select row_no, data, errors, duplicate, entity_id from import_rows where job_id = :id" + w + " order by row_no limit :l", "id", id, "l", limit);
    }

    // ---------- 2 y 3. Relacionar y validar ----------
    @Transactional
    public Job validate(UUID id, Map<String, String> mapping) {
        Job j = get(id);
        if (!List.of("SUBIDO", "VALIDADO").contains(j.status)) throw ApiException.conflict("Esta importación ya se ha ejecutado");
        List<Field> fields = FIELDS.get(j.entity);
        for (var e : mapping.entrySet()) {
            if (fields.stream().noneMatch(f -> f.key.equals(e.getKey()))) throw ApiException.invalid("Campo desconocido: " + e.getKey());
            if (e.getValue() != null && !e.getValue().isBlank() && !j.headers.contains(e.getValue())) throw ApiException.invalid("La columna «" + e.getValue() + "» no está en el archivo");
        }
        for (Field f : fields) if (f.required && (mapping.get(f.key) == null || mapping.get(f.key).isBlank())) throw ApiException.field(f.key, "Elija la columna de «" + f.label + "»");
        Lookup look = new Lookup(j.entity);
        List<Map<String, Object>> updates = new ArrayList<>();
        int valid = 0;
        int invalid = 0;
        int dup = 0;
        for (Row r : db.list(Row.class, "select row_no, data, errors, duplicate, entity_id from import_rows where job_id = :id order by row_no", "id", id)) {
            List<String> errors = new ArrayList<>();
            boolean duplicate = check(j.entity, values(r.data, mapping), look, errors);
            if (!errors.isEmpty()) invalid++;
            else if (duplicate) dup++;
            else valid++;
            updates.add(Db.p("j", id, "n", r.rowNo, "e", Db.array(errors), "d", duplicate));
        }
        db.batch("update import_rows set errors = :e::text[], duplicate = :d where job_id = :j and row_no = :n", updates);
        db.run("update import_jobs set mapping = :m::jsonb, status = 'VALIDADO', valid = :v, invalid = :i, duplicates = :d where id = :id", "m", Json.write(mapping), "v", valid, "i", invalid, "d", dup, "id", id);
        return get(id);
    }

    private static Map<String, String> values(JsonNode data, Map<String, String> mapping) {
        Map<String, String> v = new HashMap<>();
        mapping.forEach((k, h) -> {
            if (h != null && !h.isBlank()) v.put(k, data.path(h).asString("").trim());
        });
        return v;
    }

    /** Datos del despacho cargados una vez para no consultar por cada fila. */
    private final class Lookup {
        record Item(UUID id, String name, String tax) {}
        final Map<String, UUID> byTax = new HashMap<>();
        final Map<String, List<UUID>> byName = new HashMap<>();
        final Map<String, UUID> areas = new HashMap<>();
        final Map<String, UUID> statuses = new HashMap<>();
        final Map<String, UUID> staff = new HashMap<>();
        final Set<String> references = new HashSet<>();
        final Map<String, String> opponents = new HashMap<>();
        final Set<String> seen = new HashSet<>();

        Lookup(String entity) {
            for (Item c : db.list(Item.class, "select id, f_norm(display_name) as name, upper(tax_id) tax from clients where deleted_at is null")) {
                byName.computeIfAbsent(c.name, x -> new ArrayList<>()).add(c.id);
                if (c.tax != null) byTax.put(c.tax, c.id);
            }
            for (Item p : db.list(Item.class, "select p.case_id id, k.reference as name, x tax from case_parties p join cases k on k.id = p.case_id, unnest(array[f_norm(p.name), upper(p.tax_id)]) x where p.kind in ('CONTRARIO','CODEMANDADO') and x is not null")) opponents.putIfAbsent(p.tax, p.name);
            if (!entity.equals("EXPEDIENTES")) return;
            db.list(Item.class, "select id, f_norm(name) as name, null tax from practice_areas where active").forEach(a -> areas.put(a.name, a.id));
            db.list(Item.class, "select id, f_norm(name) as name, null tax from case_statuses where active").forEach(a -> statuses.put(a.name, a.id));
            db.list(Item.class, "select u.id, f_norm(u.full_name) as name, lower(u.email) tax from users u join memberships m on m.user_id = u.id where m.active and m.client_id is null").forEach(u -> {
                staff.put(u.name, u.id);
                staff.put(u.tax, u.id);
            });
            references.addAll(db.list(String.class, "select reference from cases"));
        }

        UUID client(String v) {
            String tax = TaxId.normalize(v);
            if (tax != null && byTax.containsKey(tax)) return byTax.get(tax);
            List<UUID> l = byName.getOrDefault(norm(v), List.of());
            return l.size() == 1 ? l.getFirst() : null;
        }
    }

    /** Igual que f_norm en la base de datos: sin tildes ni mayúsculas. */
    private static String norm(String s) {
        return java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase().trim();
    }

    private static boolean has(Map<String, String> v, String k) {
        return v.get(k) != null && !v.get(k).isBlank();
    }

    static String kind(Map<String, String> v) {
        String t = has(v, "tipo") ? plain(v.get("tipo")) : "";
        if (t.contains("auton")) return "AUTONOMO";
        if (t.contains("jurid") || t.contains("empresa") || t.contains("sociedad")) return "PERSONA_JURIDICA";
        if (t.contains("fisic") || t.contains("particular")) return "PERSONA_FISICA";
        String tax = has(v, "nif") ? v.get("nif").toUpperCase() : "";
        boolean company = tax.matches("[ABCDEFGHJNPQRSUVW]\\d.*") || v.getOrDefault("nombre", "").matches("(?iu).*\\b(s\\.?l\\.?u?\\.?|s\\.?a\\.?u?\\.?|sociedad)$");
        return company && !has(v, "apellidos") ? "PERSONA_JURIDICA" : "PERSONA_FISICA";
    }

    private boolean check(String entity, Map<String, String> v, Lookup look, List<String> errors) {
        for (Field f : FIELDS.get(entity)) if (f.required && !has(v, f.key)) errors.add("Falta: " + f.label);
        if (has(v, "correo") && !v.get("correo").matches("[^@\\s]+@[^@\\s]+\\.[^@\\s]+")) errors.add("Correo no válido");
        if (has(v, "nif")) {
            try {
                TaxId.check(v.get("nif"), "España", "nif");
            } catch (ApiException e) {
                errors.add("NIF no válido");
            }
        }
        for (String d : List.of("alta", "apertura")) if (has(v, d) && Tables.date(v.get(d)) == null) errors.add("Fecha no válida: " + v.get(d));
        switch (entity) {
            case "CLIENTES" -> {
                String full = norm(v.getOrDefault("nombre", "") + (has(v, "apellidos") ? " " + v.get("apellidos") : ""));
                String tax = has(v, "nif") ? TaxId.normalize(v.get("nif")) : null;
                String clash = tax != null && look.opponents.containsKey(tax) ? look.opponents.get(tax) : look.opponents.get(full);
                if (clash != null) errors.add("Posible conflicto: figura como parte contraria en " + clash + ". Dé de alta a este cliente a mano");
                return tax != null && look.byTax.containsKey(tax) || tax == null && look.byName.containsKey(full) || !look.seen.add(tax == null ? "n:" + full : tax);
            }
            case "CONTACTOS" -> {
                UUID c = has(v, "cliente") ? look.client(v.get("cliente")) : null;
                if (has(v, "cliente") && c == null) errors.add("Cliente no encontrado o repetido: " + v.get("cliente"));
                if (!errors.isEmpty()) return false;
                return !look.seen.add(norm(v.get("nombre")) + c) || db.count("select count(*) from contacts where deleted_at is null and f_norm(name) = f_norm(:n) and client_id is not distinct from :c", "n", v.get("nombre"), "c", c) > 0;
            }
            default -> {
                if (has(v, "cliente") && look.client(v.get("cliente")) == null) errors.add("Cliente no encontrado o repetido: " + v.get("cliente"));
                if (has(v, "area") && !look.areas.containsKey(norm(v.get("area")))) errors.add("Área no encontrada: " + v.get("area"));
                if (has(v, "estado") && !look.statuses.containsKey(norm(v.get("estado")))) errors.add("Estado no encontrado: " + v.get("estado"));
                if (has(v, "responsable") && !look.staff.containsKey(norm(v.get("responsable")))) errors.add("Responsable no encontrado: " + v.get("responsable"));
                if (has(v, "contrario") && look.byName.containsKey(norm(v.get("contrario")))) errors.add("Posible conflicto: la parte contraria es cliente del despacho. Abra este expediente a mano");
                return has(v, "referencia") && (look.references.contains(v.get("referencia")) || !look.seen.add(v.get("referencia")));
            }
        }
    }

    // ---------- 4. Confirmar ----------
    public Job confirm(UUID id) {
        Job j = tx.execute(s -> {
            if (db.run("update import_jobs set status = 'IMPORTADO', finished_at = now() where id = :id and status = 'VALIDADO'", "id", id) == 0) throw ApiException.conflict("Valide el archivo antes de importarlo. Si ya lo importó, no puede repetirse");
            return get(id);
        });
        Map<String, String> mapping = new HashMap<>();
        j.mapping.properties().forEach(e -> mapping.put(e.getKey(), e.getValue().asString("")));
        Lookup look = new Lookup(j.entity);
        int n = 0;
        for (Row r : rows(id, "validas", MAX_ROWS)) {
            Map<String, String> v = values(r.data, mapping);
            try {
                tx.executeWithoutResult(s -> db.run("update import_rows set entity_id = :e where job_id = :j and row_no = :n", "e", create(j.entity, v, look), "j", id, "n", r.rowNo));
                n++;
            } catch (ApiException | DataIntegrityViolationException e) {
                db.run("update import_rows set errors = array[:m] where job_id = :j and row_no = :n", "m", e instanceof ApiException ? e.getMessage() : "Ya existe un registro con estos datos", "j", id, "n", r.rowNo);
            }
        }
        db.run("update import_jobs set imported = :n where id = :id", "n", n, "id", id);
        audit.log("IMPORTAR", "IMPORTACION", id, j.fileName + ": " + n + " registros creados");
        return get(id);
    }

    private static String val(Map<String, String> v, String k) {
        return has(v, k) ? v.get(k) : null;
    }

    private UUID create(String entity, Map<String, String> v, Lookup look) {
        switch (entity) {
            case "CLIENTES" -> {
                String kind = kind(v);
                boolean company = "PERSONA_JURIDICA".equals(kind);
                return clients.createImported(new ClientService.Input(kind, company ? null : v.get("nombre"), company ? null : val(v, "apellidos"), company ? v.get("nombre") : null, val(v, "nif"), null, val(v, "telefono"), val(v, "correo"), val(v, "direccion"), val(v, "cp"), val(v, "ciudad"), val(v, "provincia"), null, null,
                        Tables.date(val(v, "alta")), has(v, "origen") ? v.get("origen") : "Importación", null, val(v, "notas"), null, null, null, null, null)).getId();
            }
            case "CONTACTOS" -> {
                String t = has(v, "tipo") ? plain(v.get("tipo")) : "";
                String kind = t.contains("represent") ? "REPRESENTANTE" : t.contains("empresa") ? "EMPRESA_VINCULADA" : t.contains("profesional") ? "PROFESIONAL" : "CONTACTO";
                return db.insert("insert into contacts (client_id, kind, name, tax_id, email, phone, company, position, notes, created_by) values (:c, :k, :n, :t, :e, :p, :co, :po, :no, :me)", "c", has(v, "cliente") ? look.client(v.get("cliente")) : null, "k", kind, "n", v.get("nombre"), "t", has(v, "nif") ? TaxId.normalize(v.get("nif")) : null,
                        "e", val(v, "correo"), "p", val(v, "telefono"), "co", val(v, "empresa"), "po", val(v, "cargo"), "no", val(v, "notas"), "me", Access.me());
            }
            default -> {
                UUID owner = has(v, "responsable") ? look.staff.get(norm(v.get("responsable"))) : Access.me();
                LocalDate opened = Tables.date(val(v, "apertura"));
                var k = cases.createImported(new CaseService.Input(v.get("asunto"), look.client(v.get("cliente")), look.areas.get(norm(v.get("area"))), val(v, "procedimiento"), null, has(v, "estado") ? look.statuses.get(norm(v.get("estado"))) : null, null, val(v, "organo"), null, val(v, "autos"), val(v, "nig"), opened, owner, null, null, null, val(v, "notas"), null, null, null, null, null, null), val(v, "referencia"));
                if (has(v, "contrario")) db.run("insert into case_parties (case_id, kind, name) values (:c, 'CONTRARIO', :n)", "c", k.getId(), "n", v.get("contrario"));
                return k.getId();
            }
        }
    }

    /** Deshace lo creado que nadie haya usado ni modificado después; lo demás se conserva y se informa. */
    public Map<String, Object> revert(UUID id) {
        Job j = tx.execute(s -> {
            if (db.run("update import_jobs set status = 'REVERTIDO', finished_at = now() where id = :id and status = 'IMPORTADO'", "id", id) == 0) throw ApiException.conflict("Solo se puede deshacer una importación completada");
            return get(id);
        });
        Auth.require("imports.manage");
        int removed = 0;
        int kept = 0;
        for (Row r : db.list(Row.class, "select row_no, data, errors, duplicate, entity_id from import_rows where job_id = :id and entity_id is not null order by row_no desc", "id", id)) {
            try {
                Integer n = tx.execute(s -> {
                    if (j.entity.equals("EXPEDIENTES")) {
                        if (db.count("select count(*) from cases where id = :i and version = 0", "i", r.entityId) == 0) return 0;
                        db.run("delete from case_status_history where case_id = :i", "i", r.entityId);
                        db.run("delete from case_parties where case_id = :i", "i", r.entityId);
                        return db.run("delete from cases where id = :i", "i", r.entityId);
                    }
                    return db.run("delete from " + (j.entity.equals("CLIENTES") ? "clients where version = 0 and id = :i" : "contacts where id = :i"), "i", r.entityId);
                });
                if (n != null && n > 0) removed++;
                else kept++;
            } catch (DataIntegrityViolationException e) {
                kept++;
            }
        }
        audit.log("DESHACER", "IMPORTACION", id, j.fileName + ": " + removed + " eliminados, " + kept + " conservados por estar en uso");
        return Map.of("removed", removed, "kept", kept);
    }

    String report(UUID id) {
        Job j = get(id);
        List<String> h = new ArrayList<>(List.of("Fila", "Resultado", "Detalle"));
        h.addAll(j.headers);
        return Tables.write(h, rows(id, null, MAX_ROWS).stream().map(r -> {
            List<String> l = new ArrayList<>(List.of(String.valueOf(r.rowNo), r.entityId != null ? "Importada" : !r.errors.isEmpty() ? "Con errores" : r.duplicate ? "Duplicada" : "Pendiente", String.join(". ", r.errors)));
            j.headers.forEach(c -> l.add(r.data.path(c).asString("")));
            return l;
        }).toList());
    }
}
