package es.folio.data;

import es.folio.comms.CommsService;
import es.folio.common.Labels;
import es.folio.common.Db;
import es.folio.security.Access;
import es.folio.security.Auth;
import es.folio.security.Can;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ContentDisposition;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** Buscador global, importación, exportación y papelera. */
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
class DataController {
    private final Db db;
    private final ImportService imports;
    private final ExportService exports;
    private final TrashService trash;

    record Hit(String type, UUID id, String title, String detail, String link) {}
    record Purge(String confirmation) {}

    // ---------- Buscador ----------
    @GetMapping("/search")
    List<Hit> search(@RequestParam String q, @RequestParam(required = false) String type) {
        String t = q.trim();
        if (t.length() < 2) return List.of();
        Hits sql = new Hits(type);
        if (Auth.can("cases.read")) {
            sql.add("EXPEDIENTE", "select \'EXPEDIENTE\' as type, k.id, k.reference || ', ' || k.title title, (select display_name from clients where id = k.client_id) detail, '/expedientes/' || k.id link from cases k where k.deleted_at is null and k.search like :l and " + Access.caseScope("k"));
            if (Auth.can("cases.content")) sql.add("PARTE", "select \'PARTE\', p.case_id, p.name, " + Labels.sql("p.kind", Labels.PARTY) + " || ' en ' || k.reference, '/expedientes/' || k.id || '/partes' from case_parties p join cases k on k.id = p.case_id where k.deleted_at is null and p.search like :l and " + Access.caseScope("k"));
        }
        if (Auth.can("clients.read")) {
            sql.add("CLIENTE", "select \'CLIENTE\' as type, c.id, c.display_name title, c.tax_id detail, '/clientes/' || c.id link from clients c where c.deleted_at is null and c.search like :l and " + Access.clientScope("c"));
            if (Auth.can("clients.read_all")) sql.add("CONTACTO", "select \'CONTACTO\' as type, x.id, x.name title, (select display_name from clients where id = x.client_id) detail, coalesce('/clientes/' || x.client_id, '/clientes/contactos') link from contacts x where x.deleted_at is null and x.search like :l");
        }
        if (Auth.can("leads.manage")) sql.add("POTENCIAL", "select \'POTENCIAL\' as type, l.id, l.name title, l.matter detail, '/clientes/potenciales?abrir=' || l.id link from leads l where l.deleted_at is null and l.client_id is null and f_norm(l.name) like :l");
        if (Auth.can("documents.read")) sql.add("DOCUMENTO", "select \'DOCUMENTO\' as type, d.id, d.name title, (select reference from cases where id = d.case_id) detail, '/documentos?abrir=' || d.id link from documents d where d.deleted_at is null and (f_norm(d.name) like :l or exists (select 1 from document_chunks ch where ch.document_id = d.id and ch.tsv @@ websearch_to_tsquery('public.es_unaccent', :q))) and " + Access.documentScope("d"));
        if (Auth.can("cases.content")) sql.add("ACTUACION", "select 'ACTUACION' as type, x.id, x.title, k.reference || ', ' || to_char(x.occurred_at at time zone 'Europe/Madrid', 'DD/MM/YYYY') detail, '/expedientes/' || k.id || '/bitacora' link from case_activities x join cases k on k.id = x.case_id where x.deleted_at is null and k.deleted_at is null and x.type <> 'CAMBIO_ESTADO' and x.tsv @@ websearch_to_tsquery('public.es_unaccent', :q) and " + Access.caseScope("k") + " order by x.occurred_at desc");
        if (Auth.can("communications.use")) sql.add("COMUNICACION", "select 'COMUNICACION' as type, t.id, t.subject title, concat_ws(', ', (select display_name from clients where id = t.client_id), (select reference from cases where id = t.case_id)) detail, '/comunicaciones/' || t.id link from communication_threads t where (f_norm(t.subject) like :l or exists (select 1 from messages m where m.thread_id = t.id and m.tsv @@ websearch_to_tsquery('public.es_unaccent', :q))) and " + CommsService.scope() + " order by t.last_message_at desc");
        if (Auth.can("tasks.use")) sql.add("TAREA", "select \'TAREA\' as type, t.id, t.title, (select reference from cases where id = t.case_id) detail, '/tareas?abrir=' || t.id link from tasks t where t.deleted_at is null and t.search like :l and (t.assignee_id = :me or " + Access.optionalCaseScope("t", "created_by") + ")");
        if (Auth.can("billing.read")) sql.add("FACTURA", "select \'FACTURA\' as type, i.id, i.full_number title, i.customer_name detail, '/facturacion/facturas/' || i.id link from invoices i where i.deleted_at is null and i.full_number is not null and (f_norm(i.full_number) like :l or f_norm(i.customer_name) like :l) and " + Access.optionalCaseScope("i", "created_by"));
        if (sql.b.isEmpty()) return List.of();
        return db.list(Hit.class, sql.b.toString(), "l", "%" + like(t) + "%", "q", t, "me", Access.me());
    }

    private String like(String t) {
        return db.one(String.class, "select f_norm(:t)", "t", t).orElse("").replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    /** Une las consultas de cada tipo. Con un tipo elegido se ejecuta solo esa, y con más resultados. */
    private static final class Hits {
        private final StringBuilder b = new StringBuilder();
        private final String type;

        Hits(String type) {
            this.type = type == null || type.isBlank() ? null : type;
        }

        void add(String kind, String select) {
            if (type != null && !type.equals(kind)) return;
            if (!b.isEmpty()) b.append(" union all ");
            b.append("(").append(select).append(" limit ").append(type == null ? 5 : 30).append(")");
        }
    }

    // ---------- Importación ----------
    @GetMapping("/imports")
    @Can("imports.manage")
    Map<String, Object> jobs() {
        return Map.of("items", imports.list(), "fields", ImportService.FIELDS, "maxRows", ImportService.MAX_ROWS);
    }

    @PostMapping(value = "/imports", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Can("imports.manage")
    Map<String, UUID> upload(@RequestPart("file") MultipartFile file, @RequestParam String entity) throws IOException {
        return Map.of("id", imports.upload(entity, file.getOriginalFilename(), file.getBytes()));
    }

    @GetMapping("/imports/{id}")
    @Can("imports.manage")
    Map<String, Object> job(@PathVariable UUID id, @RequestParam(required = false) String filter) {
        return Map.of("job", imports.get(id), "rows", imports.rows(id, filter, 100));
    }

    @PostMapping("/imports/{id}/validate")
    @Can("imports.manage")
    ImportService.Job validate(@PathVariable UUID id, @RequestBody Map<String, String> mapping) {
        return imports.validate(id, mapping);
    }

    @PostMapping("/imports/{id}/confirm")
    @Can("imports.manage")
    ImportService.Job confirm(@PathVariable UUID id) {
        return imports.confirm(id);
    }

    @PostMapping("/imports/{id}/revert")
    @Can("imports.manage")
    Map<String, Object> revert(@PathVariable UUID id) {
        return imports.revert(id);
    }

    @GetMapping("/imports/{id}/report")
    @Can("imports.manage")
    ResponseEntity<byte[]> report(@PathVariable UUID id) {
        return csv(imports.report(id).getBytes(StandardCharsets.UTF_8), "Resultado de la importación");
    }

    @GetMapping("/imports/template")
    @Can("imports.manage")
    ResponseEntity<byte[]> template(@RequestParam String entity) {
        List<ImportService.Field> f = ImportService.FIELDS.get(entity);
        if (f == null) throw es.folio.common.ApiException.notFound("Plantilla");
        return csv(Tables.write(f.stream().map(ImportService.Field::key).toList(), List.of()).getBytes(StandardCharsets.UTF_8), "Plantilla " + entity.toLowerCase());
    }

    private static ResponseEntity<byte[]> csv(byte[] data, String name) {
        return ResponseEntity.ok().header("Content-Type", "text/csv; charset=utf-8").header("Content-Disposition", ContentDisposition.attachment().filename(name + ".csv", StandardCharsets.UTF_8).build().toString()).body(data);
    }

    // ---------- Exportación ----------
    @GetMapping("/exports")
    @Can("exports.run")
    List<String> exportable() {
        return ExportService.keys();
    }

    @GetMapping("/exports/{entity}")
    @Can("exports.run")
    ResponseEntity<byte[]> export(@PathVariable String entity) {
        return csv(exports.entity(entity), entity + " " + LocalDate.now());
    }

    @GetMapping("/exports/full")
    @Can("exports.run")
    void full(@RequestParam(required = false) UUID clientId, HttpServletResponse res) throws IOException {
        exports.requireFull();
        if (clientId != null && db.count("select count(*) from clients where id = :c", "c", clientId) == 0) throw es.folio.common.ApiException.notFound("Cliente");
        res.setContentType("application/zip");
        res.setHeader("Content-Disposition", ContentDisposition.attachment().filename("Exportación " + LocalDate.now() + ".zip", StandardCharsets.UTF_8).build().toString());
        exports.full(clientId, res.getOutputStream());
    }

    // ---------- Papelera ----------
    @GetMapping("/trash")
    @Can("trash.manage")
    Map<String, Object> trash(@RequestParam(required = false) String type) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("items", trash.list(type));
        m.put("canPurge", Auth.can("trash.purge"));
        return m;
    }

    @PostMapping("/trash/{type}/{id}/restore")
    @Can("trash.manage")
    void restore(@PathVariable String type, @PathVariable UUID id) {
        trash.restore(type, id);
    }

    @PostMapping("/trash/{type}/{id}/purge")
    @Can("trash.purge")
    void purge(@PathVariable String type, @PathVariable UUID id, @RequestBody Purge p) {
        trash.purge(type, id, p.confirmation);
    }
}
