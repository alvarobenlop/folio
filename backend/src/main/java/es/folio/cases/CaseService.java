package es.folio.cases;

import es.folio.audit.Audit;
import es.folio.automation.DomainEvent;
import es.folio.common.ApiException;
import es.folio.common.Db;
import es.folio.common.Page;
import es.folio.common.TaxId;
import es.folio.crm.ConflictService;
import es.folio.security.Access;
import es.folio.security.Auth;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@Service
@RequiredArgsConstructor
public class CaseService {
    private final CaseRepository cases;
    private final Db db;
    private final Access access;
    private final Audit audit;
    private final ConflictService conflicts;
    private final ApplicationEventPublisher events;
    private final TransactionTemplate tx;

    public record Party(UUID id, @NotBlank(message = "Elija la posición") @Pattern(regexp = "CONTRARIO|ABOGADO_CONTRARIO|PROCURADOR|REPRESENTANTE|CODEMANDADO|PERITO|TESTIGO|ORGANISMO|OTRO") String kind, @NotBlank(message = "Indique el nombre") @Size(max = 200) String name,
                        String taxId, @Email(message = "Correo no válido") String email, String phone, String represents, String notes) {}
    public record Input(@NotBlank(message = "Indique el asunto") @Size(max = 250) String title, @NotNull(message = "Elija el cliente") UUID clientId, @NotNull(message = "Elija el área") UUID areaId, String procedureType, String jurisdiction, UUID statusId, String phase,
                        String court, String judicialDistrict, String courtNumber, @Pattern(regexp = "^$|[0-9 ]{15,25}", message = "El NIG tiene 19 dígitos") String nig, LocalDate openedOn, @NotNull(message = "Elija el responsable") UUID responsibleId, List<UUID> collaboratorIds,
                        @Pattern(regexp = "FIJO|HORAS|IGUALA|CUOTA") String feeType, @DecimalMin(value = "0", message = "No puede ser negativo") BigDecimal agreedFee, String description, String notes, Boolean portalVisible, String portalStatus,
                        List<@Valid Party> parties, Integer version, UUID conflictCheckId) {}
    public record Row(UUID id, String reference, String title, UUID clientId, String clientName, String areaName, String areaColor, UUID statusId, String statusName, String statusCategory, UUID responsibleId, String responsibleName, LocalDate openedOn, LocalDate closedOn,
                      String courtNumber, String court, LocalDate nextDeadline) {}
    public record Detail(UUID id, String reference, String title, UUID clientId, String clientName, UUID areaId, String areaName, String areaColor, UUID statusId, String statusName, String statusCategory, String procedureType, String jurisdiction, String phase, String court,
                         String judicialDistrict, String courtNumber, String nig, LocalDate openedOn, LocalDate closedOn, UUID responsibleId, String responsibleName, String feeType, BigDecimal agreedFee, String description, String notes, boolean portalVisible, String portalStatus,
                         int version, Instant createdAt, Instant updatedAt) {}
    public record Member(UUID id, String name, String color) {}
    public record ActivityInput(@NotBlank(message = "Elija el tipo") @Pattern(regexp = "LLAMADA|REUNION|CORREO|NOTIFICACION|PRESENTACION|RESOLUCION|ESCRITO|CONSULTA|GESTION|INTERNA") String type, Instant occurredAt, @NotBlank(message = "Indique un título") @Size(max = 250) String title,
                                String description, @Pattern(regexp = "INTERNA|CLIENTE") String visibility, List<UUID> documentIds, String idempotencyKey) {}
    public record Activity(UUID id, String type, Instant occurredAt, String title, String description, UUID userId, String userName, String visibility, String origin, List<String> documents, List<UUID> documentIds) {}
    record StatusRow(UUID id, String name, String category) {}

    private static final Map<String, String> SORT = Map.of("reference", "c.reference", "title", "c.title", "openedOn", "c.opened_on", "clientName", "k.display_name", "nextDeadline", "next_deadline");
    private static final String JOINS = " join clients k on k.id = c.client_id join practice_areas a on a.id = c.area_id join case_statuses s on s.id = c.status_id join users u on u.id = c.responsible_id";

    @Transactional(readOnly = true)
    public Page<Row> list(String q, UUID clientId, UUID areaId, UUID statusId, String category, UUID responsible, String sort, int page, int size) {
        return db.query("""
                        c.id, c.reference, c.title, c.client_id, k.display_name client_name, a.name area_name, a.color area_color, c.status_id, s.name status_name, s.category status_category, c.responsible_id, u.full_name responsible_name,
                        c.opened_on, c.closed_on, c.court_number, c.court, (select min(d.due_on) from deadlines d where d.case_id = c.id and d.deleted_at is null and d.status in ('PROPUESTO','CONFIRMADO')) next_deadline""", "cases c" + JOINS)
                .where("c.deleted_at is null").where(Access.caseScope("c"), "me", Access.me()).search("(c.search || ' ' || k.search)", q).eq("c.client_id = :cl", "cl", clientId).eq("c.area_id = :ar", "ar", areaId).eq("c.status_id = :st", "st", statusId)
                .eq("s.category = :cat", "cat", category).eq("(c.responsible_id = :r or exists (select 1 from case_lawyers cl where cl.case_id = c.id and cl.user_id = :r))", "r", responsible)
                .order(sort, SORT, "c.year desc, c.number desc").page(Row.class, page, size);
    }

    @Transactional(readOnly = true)
    public Detail detail(UUID id) {
        access.requireCase(id);
        Detail d = db.one(Detail.class, "select c.*, k.display_name client_name, a.name area_name, a.color area_color, s.name status_name, s.category status_category, u.full_name responsible_name from cases c" + JOINS + " where c.id = :id", "id", id).orElseThrow(() -> ApiException.notFound("Expediente"));
        boolean content = Auth.can("cases.content");
        boolean money = Auth.can("billing.read");
        return new Detail(d.id, d.reference, d.title, d.clientId, d.clientName, d.areaId, d.areaName, d.areaColor, d.statusId, d.statusName, d.statusCategory, d.procedureType, d.jurisdiction, d.phase, d.court, d.judicialDistrict, d.courtNumber, d.nig, d.openedOn, d.closedOn,
                d.responsibleId, d.responsibleName, d.feeType, money ? d.agreedFee : null, content ? d.description : null, content ? d.notes : null, d.portalVisible, d.portalStatus, d.version, d.createdAt, d.updatedAt);
    }

    public List<Member> team(UUID id) {
        return db.list(Member.class, "select u.id, u.full_name as name, m.color from case_lawyers l join users u on u.id = l.user_id join memberships m on m.user_id = u.id where l.case_id = :id order by u.full_name", "id", id);
    }

    public List<Party> parties(UUID id) {
        return db.list(Party.class, "select id, kind, name, tax_id, email, phone, represents, notes from case_parties where case_id = :id order by array_position(array['CONTRARIO','CODEMANDADO'], kind), created_at", "id", id);
    }

    /** La comprobación de conflictos va antes de abrir la transacción: así cada alta ocupa una sola conexión. */
    public LegalCase create(Input in) {
        Auth.require("cases.write");
        access.requireClient(in.clientId);
        String client = db.one(String.class, "select display_name from clients where id = :id", "id", in.clientId).orElseThrow();
        String clientTax = db.maps("select tax_id from clients where id = :id", "id", in.clientId).getFirst().get("taxId") instanceof String s ? s : null;
        List<ConflictService.Term> terms = new ArrayList<>(List.of(new ConflictService.Term(ConflictService.CLIENTE, client, clientTax)));
        List<Party> parties = in.parties == null ? List.of() : in.parties;
        parties.stream().filter(p -> List.of("CONTRARIO", "CODEMANDADO").contains(p.kind)).forEach(p -> terms.add(new ConflictService.Term(ConflictService.CONTRARIO, p.name, p.taxId)));
        UUID check = conflicts.gate(in.conflictCheckId, "EXPEDIENTE", in.title, terms, in.clientId);
        return tx.execute(s -> {
            LegalCase c = insert(in, null, false);
            parties.forEach(p -> addParty(c.getId(), p));
            db.run("update conflict_checks set case_id = :c where id = :k and case_id is null", "c", c.getId(), "k", check);
            return c;
        });
    }

    /** Alta con referencia de origen (importación). */
    @Transactional
    public LegalCase createImported(Input in, String reference) {
        return insert(in, reference, true);
    }

    private LegalCase insert(Input in, String reference, boolean imported) {
        LegalCase c = new LegalCase();
        apply(in, c);
        c.setOpenedOn(in.openedOn == null ? LocalDate.now() : in.openedOn);
        StatusRow st = in.statusId == null
                ? db.one(StatusRow.class, "select id, name, category from case_statuses where active order by (name = 'Abierto') desc, position limit 1").orElseThrow(() -> ApiException.invalid("El despacho no tiene estados de expediente configurados"))
                : status(in.statusId);
        c.setStatusId(st.id);
        c.setYear(c.getOpenedOn().getYear());
        c.setNumber((int) db.count("insert into case_counters (year, last_number) values (:y, 1) on conflict (org_id, year) do update set last_number = case_counters.last_number + 1 returning last_number", "y", c.getYear()));
        c.setReference(reference != null ? reference : reference(db.one(String.class, "select case_ref_pattern from organizations where id = :o", "o", Auth.user().orgId()).orElse("{YYYY}/{NNN}"), c.getYear(), c.getNumber()));
        cases.saveAndFlush(c);
        List<UUID> team = new ArrayList<>(in.collaboratorIds == null ? List.of() : in.collaboratorIds);
        // Quien abre el expediente no debe perder el acceso al asignarlo a otra persona.
        if (!Auth.can("cases.read_all") && !Access.me().equals(c.getResponsibleId()) && !team.contains(Access.me())) team.add(Access.me());
        setTeam(c, team);
        db.run("insert into case_status_history (case_id, to_status, changed_by) values (:c, :s, :me)", "c", c.getId(), "s", st.name, "me", Access.me());
        audit.log("CREAR", "EXPEDIENTE", c.getId(), "Apertura de " + c.getReference() + ": " + c.getTitle());
        if (!imported) events.publishEvent(new DomainEvent("EXPEDIENTE_ABIERTO", c.getId(), Map.of("caseId", c.getId(), "clientId", c.getClientId(), "name", c.getReference(), "responsibleId", c.getResponsibleId(),
                "area", db.one(String.class, "select name from practice_areas where id = :a", "a", c.getAreaId()).orElse(""))));
        return c;
    }

    static String reference(String pattern, int year, int number) {
        Matcher m = java.util.regex.Pattern.compile("\\{(N{1,6})}").matcher(pattern.replace("{YYYY}", String.valueOf(year)).replace("{YY}", String.format("%02d", year % 100)));
        return m.replaceFirst(r -> String.format("%0" + r.group(1).length() + "d", number));
    }

    private void setTeam(LegalCase c, List<UUID> ids) {
        db.run("delete from case_lawyers where case_id = :c", "c", c.getId());
        ids.stream().distinct().filter(u -> !u.equals(c.getResponsibleId())).forEach(u -> {
            access.requireStaff(u, "collaboratorIds");
            db.run("insert into case_lawyers (case_id, user_id) values (:c, :u)", "c", c.getId(), "u", u);
        });
    }

    private void apply(Input in, LegalCase c) {
        access.requireStaff(in.responsibleId, "responsibleId");
        c.setTitle(in.title.trim());
        c.setClientId(in.clientId);
        c.setAreaId(in.areaId);
        c.setProcedureType(in.procedureType);
        c.setJurisdiction(in.jurisdiction);
        c.setPhase(in.phase);
        c.setCourt(in.court);
        c.setJudicialDistrict(in.judicialDistrict);
        c.setCourtNumber(in.courtNumber);
        c.setNig(in.nig == null || in.nig.isBlank() ? null : in.nig.trim());
        c.setResponsibleId(in.responsibleId);
        c.setFeeType(in.feeType == null ? "FIJO" : in.feeType);
        if (Auth.can("billing.read")) c.setAgreedFee(in.agreedFee);
        c.setDescription(in.description);
        c.setNotes(in.notes);
        c.setPortalVisible(Boolean.TRUE.equals(in.portalVisible));
        c.setPortalStatus(in.portalStatus);
    }

    @Transactional
    public LegalCase update(UUID id, Input in) {
        Auth.require("cases.write");
        access.requireCaseContent(id);
        LegalCase c = cases.findById(id).orElseThrow(() -> ApiException.notFound("Expediente"));
        c.expectVersion(in.version);
        if (!c.getClientId().equals(in.clientId)) throw ApiException.field("clientId", "El cliente de un expediente no puede cambiarse: abra uno nuevo");
        Map<String, Object> before = Audit.snapshot(c);
        apply(in, c);
        if (in.openedOn != null) c.setOpenedOn(in.openedOn);
        cases.flush();
        if (in.collaboratorIds != null) setTeam(c, in.collaboratorIds);
        audit.log("MODIFICAR", "EXPEDIENTE", id, "Datos de " + c.getReference(), Audit.diff(before, c));
        return c;
    }

    private StatusRow status(UUID id) {
        return db.one(StatusRow.class, "select id, name, category from case_statuses where id = :id", "id", id).orElseThrow(() -> ApiException.field("statusId", "Estado no válido"));
    }

    record Pending(int deadlines, int tasks, int appointments, int drafts, int unpaid, int unbilled) {
        /** Vacío si no queda nada abierto. */
        String describe() {
            List<String> l = new ArrayList<>();
            add(l, deadlines, "plazo sin cumplir", "plazos sin cumplir");
            add(l, tasks, "tarea abierta", "tareas abiertas");
            add(l, appointments, "cita futura", "citas futuras");
            add(l, drafts, "factura en borrador", "facturas en borrador");
            add(l, unpaid, "factura sin cobrar", "facturas sin cobrar");
            add(l, unbilled, "trabajo o gasto sin facturar", "trabajos o gastos sin facturar");
            return String.join(", ", l);
        }

        private static void add(List<String> l, int n, String one, String many) {
            if (n > 0) l.add(n + " " + (n == 1 ? one : many));
        }
    }

    private String pending(UUID id) {
        return db.one(Pending.class, """
                select (select count(*) from deadlines where case_id = :id and deleted_at is null and status in ('PROPUESTO','CONFIRMADO')) deadlines,
                       (select count(*) from tasks where case_id = :id and deleted_at is null and status not in ('COMPLETADA','CANCELADA')) tasks,
                       (select count(*) from appointments where case_id = :id and deleted_at is null and status = 'PROGRAMADA' and starts_at > now()) appointments,
                       (select count(*) from invoices where case_id = :id and deleted_at is null and status = 'BORRADOR') drafts,
                       (select count(*) from invoices where case_id = :id and status in ('EMITIDA','PARCIAL')) unpaid,
                       (select count(*) from time_entries where case_id = :id and deleted_at is null and billable and invoice_id is null)
                         + (select count(*) from expenses where case_id = :id and deleted_at is null and billable and invoice_id is null) unbilled""", "id", id).orElseThrow().describe();
    }

    /** Cerrar con asuntos abiertos exige confirmarlo y queda anotado. Nada se borra ni se cancela al cerrar. */
    @Transactional
    public void changeStatus(UUID id, UUID statusId, String text, boolean confirmed) {
        Auth.require("cases.write");
        access.requireCaseContent(id);
        LegalCase c = cases.findById(id).orElseThrow(() -> ApiException.notFound("Expediente"));
        StatusRow from = status(c.getStatusId());
        StatusRow to = status(statusId);
        if (from.id.equals(to.id)) return;
        c.setStatusId(to.id);
        boolean closing = "CERRADO".equals(to.category) && !"CERRADO".equals(from.category);
        String open = closing ? pending(id) : "";
        if (!open.isEmpty() && !confirmed) throw new ApiException(HttpStatus.CONFLICT, "PENDIENTES", "Quedan asuntos abiertos: " + open + ". Confirme si quiere cerrarlo de todos modos", Map.of());
        String note = open.isEmpty() ? text : (text == null || text.isBlank() ? "" : text.strip() + "\n") + "Cerrado con asuntos abiertos: " + open;
        if (closing) c.setClosedOn(LocalDate.now().isBefore(c.getOpenedOn()) ? c.getOpenedOn() : LocalDate.now());
        if (!"CERRADO".equals(to.category)) c.setClosedOn(null);
        cases.flush();
        db.run("insert into case_status_history (case_id, from_status, to_status, note, changed_by) values (:c, :f, :t, :n, :me)", "c", id, "f", from.name, "t", to.name, "n", note, "me", Access.me());
        db.run("insert into case_activities (case_id, type, occurred_at, title, description, user_id, origin) values (:c, 'CAMBIO_ESTADO', now(), :t, :n, :me, :o)", "c", id, "t", "Estado: " + from.name + " → " + to.name, "n", note, "me", Access.me(), "o", Auth.user().origin());
        audit.log("CAMBIO_ESTADO", "EXPEDIENTE", id, c.getReference() + ": " + from.name + " → " + to.name);
        if (closing) events.publishEvent(new DomainEvent("EXPEDIENTE_CERRADO", id, Map.of("caseId", id, "clientId", c.getClientId(), "name", c.getReference(), "responsibleId", c.getResponsibleId()), Instant.now().toString()));
    }

    @Transactional
    public void delete(UUID id) {
        Auth.require("cases.delete");
        access.requireCase(id);
        LegalCase c = cases.findById(id).orElseThrow(() -> ApiException.notFound("Expediente"));
        c.softDelete();
        audit.log("ELIMINAR", "EXPEDIENTE", id, c.getReference() + " enviado a la papelera");
    }

    // ---------- Partes ----------
    @Transactional
    public UUID addParty(UUID caseId, Party p) {
        return db.insert("insert into case_parties (case_id, kind, name, tax_id, email, phone, represents, notes) values (:c, :k, :n, :t, :e, :p, :r, :no)",
                "c", caseId, "k", p.kind, "n", p.name.trim(), "t", TaxId.normalize(p.taxId), "e", p.email, "p", p.phone, "r", p.represents, "no", p.notes);
    }

    // ---------- Bitácora ----------
    @Transactional(readOnly = true)
    public List<Activity> activities(UUID caseId, String type, Instant from, int limit) {
        access.requireCaseContent(caseId);
        return db.query("a.id, a.type, a.occurred_at, a.title, a.description, a.user_id, u.full_name user_name, a.visibility, a.origin, array(select d.name from activity_documents ad join documents d on d.id = ad.document_id where ad.activity_id = a.id and d.deleted_at is null order by d.id) documents,"
                        + " array(select d.id from activity_documents ad join documents d on d.id = ad.document_id where ad.activity_id = a.id and d.deleted_at is null order by d.id) document_ids", "case_activities a left join users u on u.id = a.user_id")
                .where("a.case_id = :c and a.deleted_at is null", "c", caseId).eq("a.type = :t", "t", type).eq("a.occurred_at >= :f", "f", from).order(null, Map.of(), "a.occurred_at desc, a.created_at desc").list(Activity.class, limit);
    }

    @Transactional
    public UUID addActivity(UUID caseId, ActivityInput in) {
        access.requireCaseContent(caseId);
        if (in.idempotencyKey != null) {
            var existing = db.one(UUID.class, "select id from case_activities where idempotency_key = :k", "k", in.idempotencyKey);
            if (existing.isPresent()) return existing.get();
        }
        if ("CLIENTE".equals(in.visibility)) Auth.require("documents.share");
        UUID id = db.insert("insert into case_activities (case_id, type, occurred_at, title, description, user_id, visibility, origin, idempotency_key) values (:c, :t, coalesce(:at::timestamptz, now()), :ti, :d, :me, coalesce(:v, 'INTERNA'), :o, :k)",
                "c", caseId, "t", in.type, "at", in.occurredAt, "ti", in.title.trim(), "d", in.description, "me", Access.me(), "v", in.visibility, "o", Auth.user().origin(), "k", in.idempotencyKey);
        attach(id, caseId, in.documentIds);
        audit.log("CREAR", "ACTUACION", id, "Actuación en bitácora: " + in.title);
        if ("CLIENTE".equals(in.visibility)) db.one(UUID.class, "select client_id from cases where id = :c and portal_visible", "c", caseId).ifPresent(c -> events.publishEvent(new es.folio.automation.PortalNews(c, "NOVEDAD", in.title.trim(), "/portal/expedientes/" + caseId, "actuacion-" + id)));
        return id;
    }

    @Transactional
    public void updateActivity(UUID id, ActivityInput in) {
        UUID caseId = activityCase(id);
        if ("CLIENTE".equals(in.visibility)) Auth.require("documents.share");
        db.run("update case_activities set type = :t, occurred_at = coalesce(:at::timestamptz, occurred_at), title = :ti, description = :d, visibility = coalesce(:v, visibility) where id = :id", "t", in.type, "at", in.occurredAt, "ti", in.title.trim(), "d", in.description, "v", in.visibility, "id", id);
        db.run("delete from activity_documents where activity_id = :id", "id", id);
        attach(id, caseId, in.documentIds);
        audit.log("MODIFICAR", "ACTUACION", id, "Actuación en bitácora: " + in.title + ("CLIENTE".equals(in.visibility) ? " (visible para el cliente)" : ""));
    }

    @Transactional
    public void deleteActivity(UUID id) {
        activityCase(id);
        db.run("update case_activities set deleted_at = now(), deleted_by = :me where id = :id", "id", id, "me", Access.me());
        audit.log("ELIMINAR", "ACTUACION", id, "Actuación enviada a la papelera");
    }

    private UUID activityCase(UUID id) {
        UUID caseId = db.one(UUID.class, "select case_id from case_activities where id = :id and deleted_at is null and type <> 'CAMBIO_ESTADO'", "id", id).orElseThrow(() -> ApiException.notFound("Actuación"));
        access.requireCaseContent(caseId);
        return caseId;
    }

    private void attach(UUID activity, UUID caseId, List<UUID> docs) {
        if (docs == null) return;
        for (UUID d : docs) {
            access.requireDocument(d);
            int n = db.run("insert into activity_documents (activity_id, document_id) select :a, id from documents where id = :d and case_id = :c on conflict do nothing", "a", activity, "d", d, "c", caseId);
            if (n == 0) throw ApiException.field("documentIds", "El documento no pertenece a este expediente");
        }
    }
}
