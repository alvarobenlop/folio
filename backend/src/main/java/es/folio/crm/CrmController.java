package es.folio.crm;

import es.folio.audit.Audit;
import es.folio.common.ApiException;
import es.folio.common.Db;
import es.folio.common.Page;
import es.folio.common.TaxId;
import es.folio.security.Access;
import es.folio.security.Can;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
class CrmController {
    private final ClientService clients;
    private final ConflictService conflicts;
    private final LeadRepository leads;
    private final Db db;
    private final Access access;
    private final Audit audit;

    // ---------- Clientes ----------
    @GetMapping("/clients")
    @Can("clients.read")
    Page<ClientService.Row> list(@RequestParam(required = false) String q, @RequestParam(required = false) String kind, @RequestParam(required = false) String status, @RequestParam(required = false) UUID responsibleId,
                                 @RequestParam(required = false) String sort, @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "25") int size) {
        return clients.list(q, kind, status, responsibleId, sort, page, size);
    }

    @GetMapping("/clients/{id}")
    @Can("clients.read")
    Client get(@PathVariable UUID id) {
        return clients.get(id);
    }

    @PostMapping("/clients")
    @Can("clients.write")
    Client create(@Valid @RequestBody ClientService.Input in) {
        return clients.create(in);
    }

    @PutMapping("/clients/{id}")
    @Can("clients.write")
    Client update(@PathVariable UUID id, @Valid @RequestBody ClientService.Input in) {
        return clients.update(id, in);
    }

    @DeleteMapping("/clients/{id}")
    @Can("clients.delete")
    void delete(@PathVariable UUID id) {
        clients.delete(id);
    }

    /** Cronología unificada del cliente, limitada a los expedientes accesibles. */
    @GetMapping("/clients/{id}/timeline")
    @Can("clients.read")
    List<Map<String, Object>> timeline(@PathVariable UUID id) {
        access.requireClient(id);
        boolean content = es.folio.security.Auth.can("cases.content");
        boolean money = es.folio.security.Auth.can("billing.read");
        String scope = Access.caseScope("k");
        return db.maps("""
                select * from (
                  select 'EXPEDIENTE' kind, k.id ref_id, k.created_at as at, 'Apertura de ' || k.reference title, k.title detail from cases k where k.client_id = :id and k.deleted_at is null and %1$s
                  union all select 'ACTUACION', k.id, a.occurred_at, a.title, k.reference from case_activities a join cases k on k.id = a.case_id where :content and k.client_id = :id and a.deleted_at is null and k.deleted_at is null and %1$s
                  union all select 'FACTURA', i.id, i.issued_at, 'Factura ' || i.full_number, i.total || ' €' from invoices i left join cases k on k.id = i.case_id where :money and i.client_id = :id and i.issued_at is not null and (i.case_id is null or %1$s)
                  union all select 'COMUNICACION', t.id, t.last_message_at, t.subject, t.channel from communication_threads t left join cases k on k.id = t.case_id where :content and t.client_id = :id and (t.case_id is null or %1$s)
                ) x order by at desc limit 100""".formatted(scope), "id", id, "me", Access.me(), "content", content, "money", money);
    }

    // ---------- Contactos ----------
    record ContactInput(UUID clientId, @NotBlank(message = "Elija el tipo") @Pattern(regexp = "REPRESENTANTE|CONTACTO|PROFESIONAL|EMPRESA_VINCULADA") String kind, @NotBlank(message = "Indique el nombre") String name, String taxId,
                        @Email(message = "Correo no válido") String email, String phone, String company, String position, String notes) {}
    record ContactRow(UUID id, UUID clientId, String clientName, String kind, String name, String taxId, String email, String phone, String company, String position, String notes) {}

    @GetMapping("/contacts")
    @Can("clients.read")
    Page<ContactRow> contacts(@RequestParam(required = false) String q, @RequestParam(required = false) UUID clientId, @RequestParam(required = false) String kind, @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "25") int size) {
        return db.query("k.id, k.client_id, c.display_name client_name, k.kind, k.name, k.tax_id, k.email, k.phone, k.company, k.position, k.notes", "contacts k left join clients c on c.id = k.client_id")
                .where("k.deleted_at is null").where("(k.client_id is null or " + Access.clientScope("c") + ")", "me", Access.me()).search("k.search", q).eq("k.client_id = :c", "c", clientId).eq("k.kind = :kd", "kd", kind)
                .order(null, Map.of(), "k.name, k.id").page(ContactRow.class, page, size);
    }

    @PostMapping("/contacts")
    @Can("clients.write")
    @Transactional
    public Map<String, UUID> createContact(@Valid @RequestBody ContactInput in) {
        if (in.clientId != null) access.requireClient(in.clientId);
        UUID id = db.insert("insert into contacts (client_id, kind, name, tax_id, email, phone, company, position, notes, created_by) values (:c, :k, :n, :t, :e, :p, :co, :po, :no, :me)", contact(in, null));
        audit.log("CREAR", "CONTACTO", id, "Contacto " + in.name);
        return Map.of("id", id);
    }

    @PutMapping("/contacts/{id}")
    @Can("clients.write")
    @Transactional
    public void updateContact(@PathVariable UUID id, @Valid @RequestBody ContactInput in) {
        requireContact(id);
        if (in.clientId != null) access.requireClient(in.clientId);
        db.run("update contacts set client_id = :c, kind = :k, name = :n, tax_id = :t, email = :e, phone = :p, company = :co, position = :po, notes = :no where id = :id", contact(in, id));
        audit.log("MODIFICAR", "CONTACTO", id, "Contacto " + in.name);
    }

    @DeleteMapping("/contacts/{id}")
    @Can("clients.write")
    @Transactional
    public void deleteContact(@PathVariable UUID id) {
        requireContact(id);
        db.run("update contacts set deleted_at = now(), deleted_by = :me where id = :id", "id", id, "me", Access.me());
        audit.log("ELIMINAR", "CONTACTO", id, "Contacto enviado a la papelera");
    }

    private void requireContact(UUID id) {
        if (db.count("select count(*) from contacts k left join clients c on c.id = k.client_id where k.id = :id and k.deleted_at is null and (k.client_id is null or " + Access.clientScope("c") + ")", "id", id, "me", Access.me()) == 0) throw ApiException.notFound("Contacto");
    }

    private static Object[] contact(ContactInput in, UUID id) {
        return new Object[] {"c", in.clientId, "k", in.kind, "n", in.name.trim(), "t", TaxId.normalize(in.taxId), "e", in.email, "p", in.phone, "co", in.company, "po", in.position, "no", in.notes, "me", Access.me(), "id", id};
    }

    // ---------- Conflictos ----------
    record CheckRequest(@NotBlank @Pattern(regexp = "CLIENTE|EXPEDIENTE|CONSULTA") String context, @NotBlank(message = "Indique el asunto") String subject, @NotEmpty(message = "Indique a quién buscar") List<ConflictService.Term> terms, UUID excludeClientId) {}
    record Decision(boolean authorize, @NotBlank(message = "Motive la decisión") String notes) {}

    @PostMapping("/conflicts")
    @Can("clients.write")
    ConflictService.Check check(@Valid @RequestBody CheckRequest r) {
        return conflicts.run(r.context, r.subject, r.terms, r.excludeClientId);
    }

    @GetMapping("/conflicts")
    @Can("conflicts.decide")
    List<ConflictService.Head> conflictList(@RequestParam(required = false) String status) {
        return conflicts.heads("(:s::text is null or k.status = :s)", "s", status == null || status.isBlank() ? null : status);
    }

    @GetMapping("/conflicts/{id}")
    @Can("clients.write")
    ConflictService.Check conflict(@PathVariable UUID id) {
        return conflicts.get(id);
    }

    @PostMapping("/conflicts/{id}/decision")
    @Can("conflicts.decide")
    ConflictService.Check decide(@PathVariable UUID id, @Valid @RequestBody Decision d) {
        return conflicts.decide(id, d.authorize, d.notes);
    }

    // ---------- Potenciales clientes ----------
    record LeadInput(@NotBlank(message = "Indique el nombre") String name, String taxId, @Email(message = "Correo no válido") String email, String phone, String source, String area, String matter,
                     @NotNull @Pattern(regexp = "NUEVO|PENDIENTE_CONTACTAR|PRIMERA_CONSULTA|REUNION_PROGRAMADA|PRESUPUESTO_ENVIADO|PENDIENTE_ACEPTACION|NO_INTERESADO|CERRADO", message = "Use «Convertir en cliente» para ese paso") String status,
                     @DecimalMin(value = "0", message = "No puede ser negativo") BigDecimal estimatedValue, String nextAction, LocalDate followUpOn, UUID responsibleId, String notes, Integer version) {}
    record LeadRow(UUID id, String name, String taxId, String email, String phone, String source, String area, String matter, String status, BigDecimal estimatedValue, String nextAction, LocalDate followUpOn, UUID responsibleId, String responsibleName,
                   String notes, UUID clientId, Instant convertedAt, int version, Instant createdAt) {}
    record NoteRequest(@NotBlank(message = "Escriba la nota") String note) {}

    @GetMapping("/leads")
    @Can("leads.manage")
    Page<LeadRow> leads(@RequestParam(required = false) String q, @RequestParam(required = false) String status, @RequestParam(required = false) UUID responsibleId, @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "100") int size) {
        return db.query("l.*, u.full_name responsible_name", "leads l left join users u on u.id = l.responsible_id").where("l.deleted_at is null").search("f_norm(l.name || ' ' || coalesce(l.email, '') || ' ' || coalesce(l.matter, ''))", q)
                .eq("l.status = :s", "s", status).eq("l.responsible_id = :r", "r", responsibleId).order(null, Map.of(), "l.follow_up_on nulls last, l.created_at desc").page(LeadRow.class, page, size);
    }

    private Lead lead(UUID id) {
        return leads.findById(id).filter(l -> l.getDeletedAt() == null).orElseThrow(() -> ApiException.notFound("Potencial cliente"));
    }

    @PostMapping("/leads")
    @Can("leads.manage")
    @Transactional
    public Map<String, UUID> createLead(@Valid @RequestBody LeadInput in) {
        Lead l = new Lead();
        apply(in, l);
        leads.saveAndFlush(l);
        audit.log("CREAR", "POTENCIAL", l.getId(), "Potencial cliente " + l.getName());
        return Map.of("id", l.getId());
    }

    @PutMapping("/leads/{id}")
    @Can("leads.manage")
    @Transactional
    public void updateLead(@PathVariable UUID id, @Valid @RequestBody LeadInput in) {
        Lead l = lead(id);
        if ("CONVERTIDO".equals(l.getStatus())) throw ApiException.conflict("Ya es cliente: edite su ficha de cliente");
        l.expectVersion(in.version);
        Map<String, Object> before = Audit.snapshot(l);
        apply(in, l);
        leads.flush();
        if (!before.get("status").equals(l.getStatus())) db.run("insert into lead_events (lead_id, note) values (:l, :n)", "l", id, "n", "Estado: " + l.getStatus().replace('_', ' ').toLowerCase());
        audit.log("MODIFICAR", "POTENCIAL", id, "Potencial cliente " + l.getName(), Audit.diff(before, l));
    }

    private void apply(LeadInput in, Lead l) {
        access.requireStaff(in.responsibleId, "responsibleId");
        l.setName(in.name.trim());
        l.setTaxId(TaxId.check(in.taxId, null, "taxId"));
        l.setEmail(in.email);
        l.setPhone(in.phone);
        l.setSource(in.source);
        l.setArea(in.area);
        l.setMatter(in.matter);
        l.setStatus(in.status);
        l.setEstimatedValue(in.estimatedValue);
        l.setNextAction(in.nextAction);
        l.setFollowUpOn(in.followUpOn);
        l.setResponsibleId(in.responsibleId);
        l.setNotes(in.notes);
    }

    @GetMapping("/leads/{id}/events")
    @Can("leads.manage")
    List<Map<String, Object>> leadEvents(@PathVariable UUID id) {
        lead(id);
        return db.maps("select e.id, e.note, e.created_at, u.full_name author from lead_events e left join users u on u.id = e.created_by where e.lead_id = :l order by e.created_at desc", "l", id);
    }

    @PostMapping("/leads/{id}/events")
    @Can("leads.manage")
    @Transactional
    public void addLeadEvent(@PathVariable UUID id, @Valid @RequestBody NoteRequest r) {
        lead(id);
        db.run("insert into lead_events (lead_id, note) values (:l, :n)", "l", id, "n", r.note);
    }

    @PostMapping("/leads/{id}/convert")
    @Can("clients.write")
    @Transactional
    public Client convert(@PathVariable UUID id, @Valid @RequestBody ClientService.Input in) {
        Lead l = lead(id);
        if (l.getClientId() != null) throw ApiException.conflict("Este contacto ya se convirtió en cliente");
        Client c = clients.create(in);
        l.setStatus("CONVERTIDO");
        l.setClientId(c.getId());
        l.setConvertedAt(Instant.now());
        audit.log("CONVERTIR", "POTENCIAL", id, l.getName() + " pasa a ser cliente", new LinkedHashMap<>(Map.of("cliente", c.getId().toString())));
        return c;
    }

    @DeleteMapping("/leads/{id}")
    @Can("leads.manage")
    @Transactional
    public void deleteLead(@PathVariable UUID id) {
        Lead l = lead(id);
        l.softDelete();
        audit.log("ELIMINAR", "POTENCIAL", id, "Potencial cliente " + l.getName() + " enviado a la papelera");
    }
}
