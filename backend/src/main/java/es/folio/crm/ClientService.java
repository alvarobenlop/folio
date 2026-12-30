package es.folio.crm;

import es.folio.audit.Audit;
import es.folio.automation.DomainEvent;
import es.folio.common.ApiException;
import es.folio.common.Db;
import es.folio.common.Page;
import es.folio.common.TaxId;
import es.folio.security.Access;
import es.folio.security.Auth;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@Service
@RequiredArgsConstructor
public class ClientService {
    private final ClientRepository clients;
    private final Db db;
    private final Access access;
    private final Audit audit;
    private final ConflictService conflicts;
    private final ApplicationEventPublisher events;
    private final TransactionTemplate tx;

    public record Input(@NotBlank(message = "Elija el tipo") @Pattern(regexp = "PERSONA_FISICA|PERSONA_JURIDICA|AUTONOMO", message = "Tipo no válido") String kind,
                        @Size(max = 120) String firstName, @Size(max = 160) String lastName, @Size(max = 200) String legalName, @Size(max = 20) String taxId, LocalDate birthDate, @Size(max = 30) String phone,
                        @Email(message = "Correo no válido") String email, String address, @Size(max = 10) String postalCode, String city, String province, String country,
                        @Pattern(regexp = "ACTIVO|INACTIVO|ARCHIVADO", message = "Estado no válido") String status, LocalDate since, String source, UUID responsibleId, String notes,
                        @Pattern(regexp = "EMAIL|TELEFONO|WHATSAPP|PORTAL|POSTAL", message = "Preferencia no válida") String commPreference, LocalDate privacyInformedAt, Boolean marketingConsent,
                        Integer version, UUID conflictCheckId) {}
    public record Row(UUID id, String kind, String displayName, String taxId, String email, String phone, String city, String status, UUID responsibleId, String responsibleName, LocalDate since, long openCases) {}

    private static final Map<String, String> SORT = Map.of("displayName", "c.display_name", "taxId", "c.tax_id", "since", "c.since", "city", "c.city", "status", "c.status");
    private static final String COLS = """
            c.id, c.kind, c.display_name, c.tax_id, c.email, c.phone, c.city, c.status, c.responsible_id, u.full_name responsible_name, c.since,
            (select count(*) from cases k join case_statuses s on s.id = k.status_id where k.client_id = c.id and k.deleted_at is null and s.category <> 'CERRADO') open_cases""";

    @Transactional(readOnly = true)
    public Page<Row> list(String q, String kind, String status, UUID responsible, String sort, int page, int size) {
        return db.query(COLS, "clients c left join users u on u.id = c.responsible_id").where("c.deleted_at is null").where(Access.clientScope("c"), "me", Access.me()).search("c.search", q)
                .eq("c.kind = :k", "k", kind).eq("c.status = :s", "s", status).eq("c.responsible_id = :r", "r", responsible).order(sort, SORT, "c.display_name, c.id").page(Row.class, page, size);
    }

    @Transactional(readOnly = true)
    public Client get(UUID id) {
        access.requireClient(id);
        return clients.findById(id).orElseThrow(() -> ApiException.notFound("Cliente"));
    }

    /** La comprobación de conflictos va antes de abrir la transacción: así cada alta ocupa una sola conexión. */
    public Client create(Input in) {
        Auth.require("clients.write");
        Client c = new Client();
        apply(in, c);
        // Un duplicado no es un conflicto: se avisa antes de abrir una revisión.
        if (c.getTaxId() != null && db.count("select count(*) from clients where tax_id = :t and deleted_at is null", "t", c.getTaxId()) > 0) throw ApiException.duplicate("taxId", "Ya existe un cliente con ese NIF");
        UUID check = conflicts.gate(in.conflictCheckId, "CLIENTE", c.name(), List.of(new ConflictService.Term(ConflictService.CLIENTE, c.name(), c.getTaxId())), null);
        return tx.execute(s -> {
            Client saved = save(c, check);
            events.publishEvent(new DomainEvent("CLIENTE_CREADO", saved.getId(), Map.of("clientId", saved.getId(), "name", saved.name(), "kind", saved.getKind())));
            return saved;
        });
    }

    /** Alta sin puerta de conflictos: solo para importaciones, que los revisan en bloque. No lanza automatizaciones. */
    @Transactional
    public Client createImported(Input in) {
        Client c = new Client();
        apply(in, c);
        return save(c, null);
    }

    private Client save(Client c, UUID check) {
        c = clients.saveAndFlush(c);
        if (check != null) db.run("update conflict_checks set client_id = :c where id = :k and client_id is null", "c", c.getId(), "k", check);
        audit.log("CREAR", "CLIENTE", c.getId(), "Alta del cliente " + c.name());
        return c;
    }

    @Transactional
    public Client update(UUID id, Input in) {
        Auth.require("clients.write");
        Client c = get(id);
        c.expectVersion(in.version);
        Map<String, Object> before = Audit.snapshot(c);
        apply(in, c);
        clients.flush();
        audit.log("MODIFICAR", "CLIENTE", id, "Datos de " + c.name(), Audit.diff(before, c));
        return c;
    }

    private void apply(Input in, Client c) {
        boolean company = "PERSONA_JURIDICA".equals(in.kind);
        if (company && blank(in.legalName)) throw ApiException.field("legalName", "Indique la razón social");
        if (!company && blank(in.firstName)) throw ApiException.field("firstName", "Indique el nombre");
        if (in.birthDate != null && in.birthDate.isAfter(LocalDate.now())) throw ApiException.field("birthDate", "La fecha no puede ser futura");
        access.requireStaff(in.responsibleId, "responsibleId");
        c.setKind(in.kind);
        c.setFirstName(company ? null : in.firstName.trim());
        c.setLastName(company ? null : trim(in.lastName));
        c.setLegalName(trim(in.legalName));
        c.setCountry(blank(in.country) ? "España" : in.country.trim());
        c.setTaxId(TaxId.check(in.taxId, c.getCountry(), "taxId"));
        c.setBirthDate(company ? null : in.birthDate);
        c.setPhone(trim(in.phone));
        c.setEmail(trim(in.email));
        c.setAddress(trim(in.address));
        c.setPostalCode(trim(in.postalCode));
        c.setCity(trim(in.city));
        c.setProvince(trim(in.province));
        c.setStatus(in.status == null ? "ACTIVO" : in.status);
        c.setSince(in.since == null ? (c.getSince() == null ? LocalDate.now() : c.getSince()) : in.since);
        c.setSource(trim(in.source));
        c.setResponsibleId(in.responsibleId);
        c.setNotes(trim(in.notes));
        c.setCommPreference(in.commPreference == null ? "EMAIL" : in.commPreference);
        c.setPrivacyInformedAt(in.privacyInformedAt);
        c.setMarketingConsent(Boolean.TRUE.equals(in.marketingConsent));
    }

    @Transactional
    public void delete(UUID id) {
        Auth.require("clients.delete");
        Client c = get(id);
        if (db.count("select count(*) from cases where client_id = :id and deleted_at is null", "id", id) > 0) throw ApiException.conflict("Tiene expedientes activos. Archívelo o elimine antes sus expedientes");
        c.softDelete();
        audit.log("ELIMINAR", "CLIENTE", id, "Cliente " + c.name() + " enviado a la papelera");
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }

    private static String trim(String s) {
        return blank(s) ? null : s.trim();
    }
}
