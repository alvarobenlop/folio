package es.folio.ai;

import es.folio.common.Db;
import es.folio.documents.DocumentService;
import es.folio.security.Access;
import es.folio.security.Auth;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Lo que consta en un expediente, frase a frase y con su origen. Solo hechos: ninguna valoración. */
@Component
@RequiredArgsConstructor
class CaseFacts {
    record Fact(String text, String origin, UUID documentId, Integer page) {}

    /** Para quién se escribe. Fuera del despacho no salen notas internas, tareas, plazos sin confirmar ni documentos restringidos. */
    enum Reader {
        FIRM, CLIENT, OUTSIDE
    }

    private final Db db;
    private final Access access;
    private final DocumentService documents;

    /** El acceso al contenido del expediente se comprueba aquí: vale para cualquiera que lo pida. */
    List<Fact> of(UUID caseId) {
        return of(caseId, Reader.FIRM);
    }

    List<Fact> of(UUID caseId, Reader reader) {
        access.requireCaseContent(caseId);
        List<Fact> f = new ArrayList<>();
        boolean firm = reader == Reader.FIRM;
        String papers = firm ? "" : reader == Reader.CLIENT ? " and d.visibility = 'COMPARTIDO'" : " and d.visibility <> 'RESTRINGIDO'";
        f.addAll(db.list(Fact.class, """
                select 'Expediente ' || k.reference || ', «' || k.title || '», del área ' || a.name || '. Cliente: ' || c.display_name || '. Estado: ' || s.name || '. Abierto el ' || to_char(k.opened_on, 'DD/MM/YYYY') || '.' as text, 'Ficha del expediente' origin, null::uuid document_id, null::int page
                from cases k join clients c on c.id = k.client_id join practice_areas a on a.id = k.area_id join case_statuses s on s.id = k.status_id where k.id = :c
                union all select 'Se tramita ante ' || court || coalesce(', autos ' || court_number, '') || coalesce(', NIG ' || nig, '') || '.', 'Ficha del expediente', null, null from cases where id = :c and court is not null
                union all select 'Interviene ' || name || ' como ' || lower(replace(kind, '_', ' ')) || '.', 'Partes', null, null from case_parties where case_id = :c""", "c", caseId));
        if (Auth.can("deadlines.read")) f.addAll(db.list(Fact.class, "select 'Plazo «' || title || '»: vence el ' || to_char(due_on, 'DD/MM/YYYY') || case status when 'PROPUESTO' then ' (sin confirmar)' when 'CUMPLIDO' then ' (cumplido)' else '' end || '.' as text, 'Plazos' origin, null::uuid document_id, null::int page from deadlines where case_id = :c and deleted_at is null and status <> 'CANCELADO'" + (firm ? "" : " and status <> 'PROPUESTO'") + " order by due_on limit 15", "c", caseId));
        f.addAll(db.list(Fact.class, "select to_char(occurred_at at time zone 'Europe/Madrid', 'DD/MM/YYYY') || ': ' || title || coalesce('. ' || left(description, 220), '') as text, 'Bitácora' origin, null::uuid document_id, null::int page from case_activities where case_id = :c and deleted_at is null and type <> 'CAMBIO_ESTADO'" + (firm ? "" : " and visibility = 'CLIENTE'") + " order by occurred_at desc limit 12", "c", caseId));
        record Doc(UUID id, String name) {}
        if (Auth.can("documents.read")) for (Doc d : db.list(Doc.class, "select d.id, d.name from documents d where d.case_id = :c and d.deleted_at is null and d.status = 'ACTIVO' and " + Access.documentScope("d") + papers + " order by d.created_at desc limit 8", "c", caseId, "me", Access.me())) {
            LegalReader.Reading r = LegalReader.read(documents.text(d.id));
            r.findings().stream().filter(x -> List.of("importe", "fecha_resolucion", "organo").contains(x.field())).limit(3).forEach(x -> f.add(new Fact("En «" + d.name + "» consta: «" + x.quote() + "».", "Documento, página " + x.page(), d.id, x.page())));
            r.deadlines().stream().limit(2).forEach(x -> f.add(new Fact("«" + d.name + "» señala un plazo: «" + x.quote() + "».", "Documento, página " + x.page(), d.id, x.page())));
        }
        if (firm && Auth.can("tasks.use")) f.addAll(db.list(Fact.class, "select 'Pendiente: ' || title || coalesce(', para el ' || to_char(due_on, 'DD/MM/YYYY'), '') || '.' as text, 'Tareas' origin, null::uuid document_id, null::int page from tasks where case_id = :c and deleted_at is null and status not in ('COMPLETADA','CANCELADA') order by due_on nulls last limit 10", "c", caseId));
        if (firm && Auth.can("documents.read")) f.addAll(db.list(Fact.class, "select 'Documentos en el expediente: ' || string_agg(d.name, '; ' order by d.created_at) || '.' as text, 'Documentación' origin, null::uuid document_id, null::int page from documents d where d.case_id = :c and d.deleted_at is null and d.status = 'ACTIVO' and " + Access.documentScope("d") + " having count(*) > 0", "c", caseId, "me", Access.me()));
        if (reader != Reader.OUTSIDE && Auth.can("billing.read")) f.addAll(db.list(Fact.class, "select 'Facturado: ' || replace(to_char(coalesce(sum(total), 0), 'FM999999990D00'), '.', ',') || ' €. Pendiente de cobro: ' || replace(to_char(coalesce(sum(total - paid_amount) filter (where status in ('EMITIDA','PARCIAL')), 0), 'FM999999990D00'), '.', ',') || ' €.' as text, 'Facturación' origin, null::uuid document_id, null::int page from invoices where case_id = :c and status <> 'BORRADOR' having count(*) > 0", "c", caseId));
        return f;
    }
}
