package es.folio.documents;

import es.folio.common.ApiException;
import es.folio.common.Dates;
import es.folio.common.Db;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Plantillas con datos reales. Lo que falta se deja señalado entre corchetes: nunca se inventa. */
@Component("documentTemplates")
@RequiredArgsConstructor
public class Templates {
    private final Db db;

    public record Letterhead(String name, String taxId, String address, String place, String phone, String email, String iban) {}

    public Letterhead letterhead(UUID org) {
        return db.one(Letterhead.class, "select coalesce(legal_name, name) as name, tax_id, address, nullif(concat_ws(' ', postal_code, city, case when province is not null and province <> city then '(' || province || ')' end), '') place, phone, email, iban from organizations where id = :o", "o", org).orElseThrow();
    }

    public List<String> lines(Letterhead l) {
        return java.util.Arrays.asList(l.name, l.taxId == null ? null : "NIF " + l.taxId, l.address, l.place, l.phone, l.email);
    }

    public Map<String, String> variables(UUID org, UUID clientId, UUID caseId, UUID lawyer) {
        Map<String, String> v = new LinkedHashMap<>();
        Letterhead o = letterhead(org);
        v.put("fecha", Dates.es(LocalDate.now()));
        v.put("despacho.razon", o.name);
        v.put("despacho.nif", o.taxId);
        v.put("despacho.direccion", join(o.address, o.place));
        v.put("despacho.ciudad", db.one(String.class, "select city from organizations where id = :o", "o", org).orElse(null));
        if (caseId != null) {
            Map<String, Object> k = db.maps("select reference, title, court, court_number, client_id, responsible_id from cases where id = :c", "c", caseId).stream().findFirst().orElseThrow(() -> ApiException.notFound("Expediente"));
            v.put("expediente.referencia", (String) k.get("reference"));
            v.put("expediente.titulo", (String) k.get("title"));
            v.put("expediente.organo", (String) k.get("court"));
            v.put("expediente.autos", (String) k.get("courtNumber"));
            clientId = (UUID) k.get("clientId");
            if (lawyer == null) lawyer = (UUID) k.get("responsibleId");
            v.put("contrario.nombre", String.join(", ", db.list(String.class, "select name from case_parties where case_id = :c and kind in ('CONTRARIO','CODEMANDADO') order by created_at", "c", caseId)));
        }
        if (clientId != null) {
            Map<String, Object> c = db.maps("select display_name, tax_id, address, postal_code, city from clients where id = :c", "c", clientId).stream().findFirst().orElseThrow(() -> ApiException.notFound("Cliente"));
            v.put("cliente.nombre", (String) c.get("displayName"));
            v.put("cliente.nif", (String) c.get("taxId"));
            v.put("cliente.direccion", join((String) c.get("address"), join((String) c.get("postalCode"), (String) c.get("city"))));
        }
        if (lawyer != null) v.put("abogado.nombre", db.one(String.class, "select full_name from users where id = :u", "u", lawyer).orElse(null));
        return v;
    }

    public String body(String kind) {
        return db.one(String.class, "select body from document_templates where kind = :k order by updated_at desc limit 1", "k", kind).orElseThrow(() -> ApiException.invalid("El despacho no tiene plantilla de este tipo"));
    }

    public static String fill(String body, Map<String, String> v) {
        String s = body;
        for (var e : v.entrySet()) if (e.getValue() != null && !e.getValue().isBlank()) s = s.replace("{{" + e.getKey() + "}}", e.getValue());
        return java.util.regex.Pattern.compile("\\{\\{([^}]+)}}").matcher(s).replaceAll(m -> java.util.regex.Matcher.quoteReplacement("[PENDIENTE: " + m.group(1).replace('.', ' ') + "]"));
    }

    private static String join(String a, String b) {
        return a == null || a.isBlank() ? b : b == null || b.isBlank() ? a : a + ", " + b;
    }
}
