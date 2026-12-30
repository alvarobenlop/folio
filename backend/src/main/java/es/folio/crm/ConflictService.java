package es.folio.crm;

import es.folio.common.Labels;
import es.folio.audit.Audit;
import es.folio.common.ApiException;
import es.folio.common.Db;
import es.folio.common.TaxId;
import es.folio.security.Access;
import es.folio.security.Auth;
import es.folio.tenant.TenantRunner;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Búsqueda de posibles conflictos de intereses. Señala coincidencias; la decisión es siempre de una
 * persona autorizada y queda registrada. Busca en todo el despacho, pero no revela el contenido de
 * expedientes a los que quien consulta no tiene acceso.
 */
@Service
@RequiredArgsConstructor
public class ConflictService {
    public static final String CLIENTE = "CLIENTE";
    public static final String CONTRARIO = "CONTRARIO";
    private final Db db;
    private final Audit audit;
    private final TenantRunner tenants;

    /** role: posición de esta persona en el asunto que se quiere aceptar. */
    public record Term(String role, String name, String taxId) {}
    public record Match(UUID id, String term, String sourceType, UUID sourceId, String matchedName, String matchedTaxId, String relation, boolean exact, BigDecimal score) {}
    public record Check(UUID id, String context, String subject, List<String> terms, String status, String decisionNotes, String decidedByName, Instant decidedAt, String createdByName, Instant createdAt, List<Match> matches) {}
    record Head(UUID id, String context, String subject, List<String> terms, String status, String decisionNotes, String decidedByName, Instant decidedAt, String createdByName, Instant createdAt) {}
    record Hit(String sourceType, UUID sourceId, String matchedName, String matchedTaxId, String relation, boolean exact, BigDecimal score) {}

    private static final String FIND = """
            with t as (select f_norm(:name) n, :tax::text tax)
            select * from (
              select 'CLIENTE' source_type, c.id source_id, c.display_name matched_name, c.tax_id matched_tax_id,
                     case when c.deleted_at is not null or c.status <> 'ACTIVO' then 'Antiguo cliente' else 'Cliente del despacho' end relation,
                     (c.tax_id = t.tax or f_norm(c.display_name) = t.n) exact, case when c.tax_id = t.tax then 1 else word_similarity(t.n, c.search) end::numeric(4,3) score
              from clients c, t where :inClients and (c.tax_id = t.tax or t.n <%% c.search) and (:exclude::uuid is null or c.id <> :exclude)
              union all
              select 'CONTACTO', k.id, k.name, k.tax_id, case k.kind when 'EMPRESA_VINCULADA' then 'Empresa vinculada a ' when 'REPRESENTANTE' then 'Representante de ' else 'Contacto de ' end || coalesce(c.display_name, 'el despacho'),
                     (k.tax_id = t.tax or f_norm(k.name) = t.n), case when k.tax_id = t.tax then 1 else word_similarity(t.n, k.search) end::numeric(4,3)
              from contacts k left join clients c on c.id = k.client_id, t where :inClients and k.deleted_at is null and (k.tax_id = t.tax or t.n <%% k.search) and (:exclude::uuid is null or k.client_id is distinct from :exclude)
              union all
              select 'PARTE', p.case_id, p.name, p.tax_id,
                     """ + Labels.sql("p.kind", Labels.PARTY) + """
                     || case when %s then ' en ' || k.reference else ' en un expediente al que usted no tiene acceso' end,
                     (p.tax_id = t.tax or f_norm(p.name) = t.n), case when p.tax_id = t.tax then 1 else word_similarity(t.n, p.search) end::numeric(4,3)
              from case_parties p join cases k on k.id = p.case_id, t where (p.tax_id = t.tax or t.n <%% p.search) and (:role = 'CLIENTE' or p.kind not in ('CONTRARIO','CODEMANDADO','ORGANISMO'))
              union all
              select 'POTENCIAL', l.id, l.name, l.tax_id, 'Consulta previa de potencial cliente', (l.tax_id = t.tax or f_norm(l.name) = t.n), case when l.tax_id = t.tax then 1 else word_similarity(t.n, f_norm(l.name)) end::numeric(4,3)
              from leads l, t where :role = 'CONTRARIO' and l.deleted_at is null and l.client_id is null and (l.tax_id = t.tax or t.n <%% f_norm(l.name))
            ) x order by exact desc, score desc, source_type, source_id, matched_name limit 25""";

    @Transactional
    public Check run(String context, String subject, List<Term> terms, UUID excludeClient) {
        List<Term> clean = terms.stream().filter(ConflictService::searchable).toList();
        if (clean.isEmpty()) throw ApiException.invalid("Indique al menos un nombre de tres letras o un NIF");
        Map<String, Match> found = search(clean, excludeClient);
        List<String> labels = clean.stream().map(ConflictService::label).toList();
        UUID id = db.insert("insert into conflict_checks (context, subject, terms, status) values (:c, :s, :t::text[], :st)", "c", context, "s", subject, "t", Db.array(labels), "st", found.isEmpty() ? "SIN_COINCIDENCIAS" : "PENDIENTE");
        for (Match m : found.values()) {
            db.run("insert into conflict_matches (check_id, term, source_type, source_id, matched_name, matched_tax_id, relation, exact, score) values (:k, :t, :st, :sid, :n, :x, :r, :e, :s)",
                    "k", id, "t", m.term, "st", m.sourceType, "sid", m.sourceId, "n", m.matchedName, "x", m.matchedTaxId, "r", m.relation, "e", m.exact, "s", m.score);
        }
        audit.log("COMPROBAR_CONFLICTO", "CONFLICTO", id, "Conflicto de intereses: " + subject + " (" + found.size() + " coincidencias)");
        return get(id);
    }

    private Map<String, Match> search(List<Term> terms, UUID excludeClient) {
        Map<String, Match> found = new LinkedHashMap<>();
        for (Term t : terms) {
            String name = t.name == null || t.name.isBlank() ? "\u0001" : t.name.trim();
            // Un cliente ya aceptado no choca consigo mismo: solo se busca en el lado contrario.
            boolean inClients = !(CLIENTE.equals(t.role) && excludeClient != null);
            for (Hit h : db.list(Hit.class, FIND.formatted(Access.caseScope("k")), "name", name, "tax", TaxId.normalize(t.taxId), "role", t.role, "inClients", inClients, "exclude", excludeClient, "me", Access.me())) {
                found.putIfAbsent(key(h.sourceType, h.sourceId, h.matchedName), new Match(null, t.name == null || t.name.isBlank() ? t.taxId : t.name.trim(), h.sourceType, h.sourceId, h.matchedName, h.matchedTaxId, h.relation, h.exact, h.score));
            }
        }
        return found;
    }

    private static boolean searchable(Term t) {
        return t.name != null && t.name.trim().length() >= 3 || t.taxId != null && !t.taxId.isBlank();
    }

    private static String key(String type, UUID id, String name) {
        return type + id + name;
    }

    private static String label(Term t) {
        String tax = TaxId.normalize(t.taxId);
        return (t.name == null ? "" : t.name.trim()) + (tax == null ? "" : " [" + tax + "]");
    }

    public Check get(UUID id) {
        Head h = heads("k.id = :id", "id", id).stream().findFirst().orElseThrow(() -> ApiException.notFound("Comprobación"));
        return new Check(h.id, h.context, h.subject, h.terms, h.status, h.decisionNotes, h.decidedByName, h.decidedAt, h.createdByName, h.createdAt,
                db.list(Match.class, "select id, term, source_type, source_id, matched_name, matched_tax_id, relation, exact, score from conflict_matches where check_id = :id order by exact desc, score desc", "id", id));
    }

    List<Head> heads(String where, Object... kv) {
        return db.list(Head.class, "select k.id, k.context, k.subject, k.terms, k.status, k.decision_notes, d.full_name decided_by_name, k.decided_at, u.full_name created_by_name, k.created_at from conflict_checks k left join users d on d.id = k.decided_by left join users u on u.id = k.created_by where " + where + " order by k.created_at desc limit 200", kv);
    }

    @Transactional
    public Check decide(UUID id, boolean authorize, String notes) {
        Auth.require("conflicts.decide");
        int n = db.run("update conflict_checks set status = :s, decision_notes = :n, decided_by = :me, decided_at = now() where id = :id and status = 'PENDIENTE'", "s", authorize ? "AUTORIZADO" : "RECHAZADO", "n", notes, "me", Access.me(), "id", id);
        if (n == 0) throw ApiException.conflict("Esta comprobación ya estaba resuelta");
        Check c = get(id);
        audit.log("DECIDIR_CONFLICTO", "CONFLICTO", id, (authorize ? "Autorizado" : "Rechazado") + ": " + c.subject + ". Motivo: " + notes);
        return c;
    }

    /**
     * Puerta previa al alta. Sin comprobación, la ejecuta; con coincidencias pendientes, detiene el alta
     * y devuelve el identificador para que la revise quien corresponda.
     */
    public UUID gate(UUID checkId, String context, String subject, List<Term> terms, UUID excludeClient) {
        // En transacción propia: la comprobación debe conservarse aunque el alta se detenga.
        Check c = checkId == null ? tenants.inOrg(Auth.user().orgId(), Access.me(), () -> run(context, subject, terms, excludeClient)) : get(checkId);
        if (checkId != null) {
            List<String> required = new ArrayList<>(terms.stream().map(ConflictService::label).toList());
            required.removeAll(c.terms);
            // Se busca otra vez: quien autorizó (o no encontró nada) pudo mirar a la persona en otro papel, excluir un cliente o hacerlo hace meses.
            Set<String> reviewed = c.matches.stream().map(m -> key(m.sourceType, m.sourceId, m.matchedName)).collect(java.util.stream.Collectors.toSet());
            if (!required.isEmpty() || !reviewed.containsAll(search(terms.stream().filter(ConflictService::searchable).toList(), excludeClient).keySet())) throw new ApiException(HttpStatus.CONFLICT, "CONFLICTO_DESACTUALIZADO", "Los datos han cambiado desde la comprobación de conflictos. Repítala antes de continuar", Map.of());
        }
        switch (c.status) {
            case "PENDIENTE" -> throw new ApiException(HttpStatus.CONFLICT, "CONFLICTO_INTERESES", "Hay posibles conflictos de intereses que debe revisar una persona autorizada", Map.of("checkId", c.id.toString()));
            case "RECHAZADO" -> throw new ApiException(HttpStatus.CONFLICT, "CONFLICTO_RECHAZADO", "La aceptación se rechazó por conflicto de intereses", Map.of("checkId", c.id.toString()));
            default -> { }
        }
        return c.id;
    }
}
