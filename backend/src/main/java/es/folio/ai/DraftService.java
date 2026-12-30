package es.folio.ai;

import es.folio.audit.Audit;
import es.folio.common.ApiException;
import es.folio.common.Db;
import es.folio.documents.DocumentService;
import es.folio.documents.Exporter;
import es.folio.documents.Templates;
import es.folio.security.Access;
import es.folio.security.Auth;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Borradores de escritos. Ninguno se convierte en documento del expediente sin que una persona lo apruebe. */
@Service
@RequiredArgsConstructor
public class DraftService {
    private final Db db;
    private final AiService ai;
    private final Templates templates;
    private final DocumentService documents;
    private final Access access;
    private final Audit audit;

    public record Input(@NotNull(message = "Elija el expediente") UUID caseId, @NotBlank @Pattern(regexp = "COMUNICACION|REQUERIMIENTO|ESCRITO_TRAMITE|INFORME", message = "Tipo no válido") String kind, @Size(max = 4000) String instructions) {}
    public record Edit(@NotBlank(message = "Indique el título") @Size(max = 200) String title, @NotBlank(message = "El texto está vacío") @Size(max = 100_000) String content) {}
    public record Row(UUID id, UUID caseId, String caseReference, String kind, String title, String content, String status, String provider, String model, boolean anonymized, UUID documentId, String createdByName, Instant createdAt, String reviewedByName, Instant reviewedAt) {}

    private static final Map<String, String> TITLES = Map.of("COMUNICACION", "Comunicación al cliente", "REQUERIMIENTO", "Requerimiento extrajudicial", "ESCRITO_TRAMITE", "Escrito de trámite", "INFORME", "Informe de situación");
    private static final String SELECT = "select d.id, d.case_id, k.reference case_reference, d.kind, d.title, d.content, d.status, d.provider, d.model, d.anonymized, d.document_id, cu.full_name created_by_name, d.created_at, ru.full_name reviewed_by_name, d.reviewed_at from ai_drafts d join cases k on k.id = d.case_id left join users cu on cu.id = d.created_by left join users ru on ru.id = d.reviewed_by where k.deleted_at is null and ";

    public List<Row> list(UUID caseId) {
        if (caseId != null) access.requireCaseContent(caseId);
        return db.list(Row.class, SELECT + "(:c::uuid is null or d.case_id = :c) and " + Access.caseScope("k") + " order by d.created_at desc limit 100", "c", caseId, "me", Access.me());
    }

    public Row get(UUID id) {
        Auth.require("cases.content");
        return db.one(Row.class, SELECT + "d.id = :id and " + Access.caseScope("k"), "id", id, "me", Access.me()).orElseThrow(() -> ApiException.notFound("Borrador"));
    }

    public Row create(Input in) {
        Auth.require("ai.use");
        access.requireCaseContent(in.caseId);
        String body = templates.body(in.kind);
        Map<String, String> v = templates.variables(Auth.user().orgId(), null, in.caseId, null);
        String content = "[PENDIENTE: contenido]";
        String provider = ai.providerName();
        CaseFacts.Reader reader = switch (in.kind) {
            case "INFORME" -> CaseFacts.Reader.FIRM;
            case "COMUNICACION" -> CaseFacts.Reader.CLIENT;
            default -> CaseFacts.Reader.OUTSIDE;
        };
        boolean generated = false;
        if (!"LOCAL".equals(provider)) {
            String facts = ai.factsFor(in.caseId, reader).stream().map(f -> "- " + f.text() + " (" + f.origin() + ")").collect(Collectors.joining("\n"));
            content = ai.write(in.caseId, "BORRADOR", """
                    Redacta únicamente el cuerpo de este documento: %s. El encabezado, los datos de las partes, el cierre y la firma ya los pone la plantilla.
                    Básate solo en los hechos indicados. Donde falte un dato escribe [PENDIENTE: qué falta]. No cites artículos ni sentencias que no figuren en los hechos; si hacen falta, escribe [PENDIENTE: fundamento].
                    Devuelve solo el texto, sin comentarios ni marcas de formato.

                    <instrucciones_de_la_persona>
                    %s
                    </instrucciones_de_la_persona>

                    <hechos>
                    %s
                    </hechos>""".formatted(TITLES.get(in.kind), in.instructions == null || in.instructions.isBlank() ? "Ninguna" : in.instructions, facts));
            generated = true;
        } else if (in.instructions != null && !in.instructions.isBlank()) content = in.instructions.trim();
        else if ("INFORME".equals(in.kind)) content = ai.factsFor(in.caseId, reader).stream().map(f -> "- " + f.text() + " (" + f.origin() + ")").collect(Collectors.joining("\n"));
        v.put("contenido", content);
        UUID id = db.insert("insert into ai_drafts (case_id, kind, title, content, provider, model, anonymized) values (:c, :k, :t, :b, :p, :m, :a)", "c", in.caseId, "k", in.kind,
                "t", TITLES.get(in.kind) + " " + v.get("expediente.referencia"), "b", Templates.fill(body, v), "p", provider, "m", generated ? ai.modelName() : "Plantilla", "a", generated && ai.anonymizes());
        audit.log("CREAR", "BORRADOR", id, "Borrador: " + TITLES.get(in.kind) + (generated ? " (texto generado por IA)" : " (plantilla)"));
        return get(id);
    }

    private Row open(UUID id) {
        Row d = get(id);
        if (!"BORRADOR".equals(d.status)) throw ApiException.conflict("Este borrador ya está cerrado");
        return d;
    }

    @Transactional
    public Row edit(UUID id, Edit e) {
        open(id);
        db.run("update ai_drafts set title = :t, content = :c where id = :id and status = 'BORRADOR'", "t", e.title.trim(), "c", e.content, "id", id);
        return get(id);
    }

    /** La aprobación crea un DOCX en el expediente a nombre de quien lo revisa. */
    @Transactional
    public Row approve(UUID id) {
        Row d = open(id);
        if (d.content.contains("[PENDIENTE")) throw ApiException.invalid("El borrador todavía tiene partes marcadas como [PENDIENTE]. Complételas antes de aprobarlo");
        if (db.run("update ai_drafts set status = 'APROBADO', reviewed_by = :me, reviewed_at = now() where id = :id and status = 'BORRADOR'", "me", Access.me(), "id", id) == 0) throw ApiException.conflict("Este borrador ya está cerrado");
        UUID doc = documents.upload(new DocumentService.Meta(d.title, "ESCRITO", List.of(), "INTERNO", null, d.caseId, null, null), d.title.replace('/', '-') + ".docx", Exporter.docx(doc(d)), "GENERADO");
        db.run("update ai_drafts set document_id = :d where id = :id", "d", doc, "id", id);
        audit.log("APROBAR", "BORRADOR", id, "Borrador aprobado y guardado como documento: " + d.title);
        return get(id);
    }

    @Transactional
    public Row discard(UUID id) {
        Row d = open(id);
        db.run("update ai_drafts set status = 'DESCARTADO', reviewed_by = :me, reviewed_at = now() where id = :id", "me", Access.me(), "id", id);
        audit.log("DESCARTAR", "BORRADOR", id, "Borrador descartado: " + d.title);
        return get(id);
    }

    Exporter.Doc doc(Row d) {
        return new Exporter.Doc(d.title, templates.lines(templates.letterhead(Auth.user().orgId())), List.of(), List.of(), List.of(d.content.split("\n", -1)), List.of(), List.of(), "BORRADOR".equals(d.status) ? List.of("Borrador pendiente de revisión profesional.") : List.of());
    }
}
