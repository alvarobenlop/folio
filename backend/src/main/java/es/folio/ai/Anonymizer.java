package es.folio.ai;

import es.folio.common.Crypto;
import es.folio.common.Db;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Seudonimización reversible antes de enviar texto a un proveedor externo. Sustituye identidades conocidas
 * por el despacho y patrones inequívocos (NIF, IBAN, correo, teléfono, NIG, domicilio, tratamientos).
 * No garantiza anonimato absoluto: un nombre suelto que nadie ha registrado puede pasar.
 * La correspondencia de cada expediente se guarda cifrada y separada del texto.
 */
@Component
@RequiredArgsConstructor
public class Anonymizer {
    private static final int MAX_ENTITIES = 20_000;
    private final Db db;
    private final Crypto crypto;
    private final TransactionTemplate tx;

    record Known(String kind, String name, String taxId, String email, String phone, String address) {}
    record Entity(String kind, String folded, String value) {}
    record Span(int from, int to, String kind, String value) {}
    record Mapping(String token, String valueEnc) {}

    private static final String LETTER = "[A-ZÁÉÍÓÚÜÑ][a-záéíóúüñç'-]+";
    static final Map<String, Pattern> PATTERNS = new LinkedHashMap<>();

    static {
        PATTERNS.put("IBAN", Pattern.compile("\\b[A-Z]{2}\\d{2}(?:[ -]?\\d{4}){5}\\b"));
        PATTERNS.put("NIG", Pattern.compile("\\b\\d{5}[ .-]?\\d{2}[ .-]?\\d[ .-]?\\d{4}[ .-]?\\d{7}\\b"));
        PATTERNS.put("NIF", Pattern.compile("\\b(?:[XYZ]-?\\d{7}-?[A-Z]|\\d{8}[ -]?[A-Z]|[ABCDEFGHJNPQRSUVW]-?\\d{7}-?[0-9A-J])\\b"));
        PATTERNS.put("EMAIL", Pattern.compile("(?<![\\w.+-])[\\w.+-]{1,64}@[\\w-]{1,63}(?:\\.[\\w-]{1,63}){1,6}"));
        PATTERNS.put("TELEFONO", Pattern.compile("(?<![\\d/.,-])(?:\\+34[ .-]?)?[6789]\\d{2}[ .-]?\\d{3}[ .-]?\\d{3}(?![\\d/])|(?<![\\d/.,-])(?:\\+34[ .-]?)?[6789]\\d{2}(?:[ .-]?\\d{2}){3}(?![\\d/])"));
        PATTERNS.put("DIRECCION", Pattern.compile("(?iu:\\b(?:calle|c/|avenida|avda\\.?|plaza|paseo|ronda|travesía|camino|carretera))\\s+[^\\n,;.]{3,60}(?:,?\\s*(?:n[º°.]\\s*)?\\d{1,4}\\b)?"));
        PATTERNS.put("PERSONA", Pattern.compile("\\b(?:D\\.|D\\.?[ªº]|Dña\\.?|[Dd]on|[Dd]oña|DON|DOÑA|[Ss]r\\.?|[Ss]ra\\.?|[Ss]rta\\.?|[Ss]eñora?)\\s+(" + LETTER + "(?:\\s+(?:de|del|la|los|las|y|i)\\b|\\s+" + LETTER + "){0,4})"));
        // Etiquetas procesales: lo que sigue es un nombre aunque no esté en la base de datos.
        PATTERNS.put("PARTE", Pattern.compile("(?imu)^[ \\t]*(?:demandantes?|demandad[oa]s?|actora?|recurrentes?|recurrid[oa]s?|ejecutantes?|ejecutad[oa]s?|denunciantes?|investigad[oa]s?|abogad[oa]s?|letrad[oa]s?|procuradora?)\\s*:\\s*([^\\n,;(]{3,80}?)[ \\t]{0,10}[.,;]?[ \\t]{0,10}$"));
    }

    private static final Pattern TOKEN = Pattern.compile("\\[(?:CLIENTE|PARTE|PERSONA|ABOGADO|NIF|NIG|EMAIL|TELEFONO|IBAN|DIRECCION)_\\d+]");

    /** Mismo tamaño que el original: cada carácter se sustituye por su base sin tilde y en minúscula. */
    static String fold(String s) {
        StringBuilder b = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = Character.toLowerCase(s.charAt(i));
            b.append(c < 128 ? c : Normalizer.normalize(String.valueOf(c), Normalizer.Form.NFD).charAt(0));
        }
        return b.toString();
    }

    public Session open(UUID caseId) {
        List<Entity> known = new ArrayList<>();
        List<Known> rows = new ArrayList<>();
        rows.addAll(db.list(Known.class, "select 'CLIENTE' kind, display_name as name, tax_id, email, phone, address from clients order by updated_at desc limit " + MAX_ENTITIES));
        rows.addAll(db.list(Known.class, "select 'PARTE' kind, name, tax_id, email, phone, null address from case_parties where kind <> 'ORGANISMO' order by created_at desc limit " + MAX_ENTITIES));
        rows.addAll(db.list(Known.class, "select 'PERSONA' kind, name, tax_id, email, phone, null address from contacts union all select 'PERSONA', name, tax_id, email, phone, null from leads where client_id is null limit " + MAX_ENTITIES));
        rows.addAll(db.list(Known.class, "select 'ABOGADO' kind, u.full_name as name, null tax_id, u.email, null phone, null address from users u join memberships m on m.user_id = u.id where m.client_id is null"));
        for (Known k : rows) {
            for (String v : variants(k.name)) known.add(new Entity(k.kind, fold(v), k.name));
            add(known, "NIF", k.taxId);
            add(known, "EMAIL", k.email);
            add(known, "TELEFONO", k.phone);
            add(known, "DIRECCION", k.address);
        }
        known.sort(Comparator.comparingInt((Entity e) -> e.folded.length()).reversed());
        return new Session(caseId, known);
    }

    private static void add(List<Entity> out, String kind, String value) {
        if (value != null && value.trim().length() >= 6) out.add(new Entity(kind, fold(value.trim()), value.trim()));
    }

    /** Nombre completo y formas habituales de citarlo. Nunca una sola palabra corta: borraría texto común. */
    static List<String> variants(String name) {
        List<String> v = new ArrayList<>();
        if (name == null || name.isBlank()) return v;
        String n = Normalizer.normalize(name.trim(), Normalizer.Form.NFC).replaceAll("\\s+", " ");
        if (n.contains(" ") || n.length() >= 6) v.add(n);
        String company = n.replaceAll("(?iu)[, ]+(s\\.?\\s?l\\.?(?:\\s?[up]\\.?)?|s\\.?\\s?a\\.?(?:\\s?u\\.?)?|s\\.?\\s?c\\.?|c\\.?\\s?b\\.?|sociedad limitada|sociedad anónima)$", "");
        if (!company.equals(n)) {
            if (company.contains(" ") || company.length() >= 6) v.add(company);
            return v;
        }
        String[] w = n.split(" ");
        if (w.length >= 3) {
            v.add(String.join(" ", java.util.Arrays.copyOfRange(w, w.length - 2, w.length)));
            v.add(String.join(" ", java.util.Arrays.copyOfRange(w, 0, w.length - 1)));
        }
        return v;
    }

    /** Correspondencia abierta para una conversación o expediente. Con expediente, los códigos son estables entre sesiones. */
    public final class Session {
        private final UUID caseId;
        private final List<Entity> known;
        private final Map<String, String> tokenByValue = new HashMap<>();
        private final Map<String, String> valueByToken = new HashMap<>();
        private final Map<String, Integer> last = new HashMap<>();
        private int replaced;

        private Session(UUID caseId, List<Entity> known) {
            this.caseId = caseId;
            this.known = known;
            if (caseId != null) load();
        }

        private void load() {
            for (Mapping m : db.list(Mapping.class, "select token, value_enc from anonymization_mappings where case_id = :c", "c", caseId)) remember(m.token, crypto.decryptText(m.valueEnc));
        }

        private void remember(String token, String value) {
            tokenByValue.put(fold(value), token);
            valueByToken.put(token, value);
            int cut = token.lastIndexOf('_');
            last.merge(token.substring(1, cut), Integer.parseInt(token.substring(cut + 1, token.length() - 1)), Math::max);
        }

        public synchronized String hide(String raw) {
            if (raw == null || raw.isBlank()) return raw;
            String text = Normalizer.normalize(raw, Normalizer.Form.NFC);
            String f = fold(text);
            List<Span> spans = new ArrayList<>();
            for (Entity e : known) {
                for (int i = f.indexOf(e.folded); i >= 0; i = f.indexOf(e.folded, i + 1)) {
                    int end = i + e.folded.length();
                    if (edge(f, i - 1) && edge(f, end)) spans.add(new Span(i, end, e.kind, e.value));
                }
            }
            PATTERNS.forEach((kind, re) -> {
                Matcher m = re.matcher(text);
                while (m.find()) {
                    int g = m.groupCount() > 0 && m.group(1) != null ? 1 : 0;
                    spans.add(new Span(m.start(g), m.end(g), kind, m.group(g).trim()));
                }
            });
            // Lo ya sustituido (historial) no se vuelve a tocar.
            Matcher t = TOKEN.matcher(text);
            while (t.find()) spans.add(new Span(t.start(), t.end(), null, null));
            spans.sort(Comparator.comparing((Span s) -> s.kind != null).thenComparing(s -> s.from - s.to));
            boolean[] used = new boolean[text.length()];
            List<Span> chosen = new ArrayList<>();
            for (Span s : spans) {
                boolean free = true;
                for (int i = s.from; i < s.to && free; i++) free = !used[i];
                if (!free) continue;
                java.util.Arrays.fill(used, s.from, s.to, true);
                if (s.kind != null) chosen.add(s);
            }
            chosen.sort(Comparator.comparingInt(Span::from));
            StringBuilder b = new StringBuilder();
            int at = 0;
            for (Span s : chosen) {
                b.append(text, at, s.from).append(token(s));
                at = s.to;
            }
            replaced += chosen.size();
            return b.append(text.substring(at)).toString();
        }

        private static boolean edge(String s, int i) {
            return i < 0 || i >= s.length() || !Character.isLetterOrDigit(s.charAt(i));
        }

        private String token(Span s) {
            String existing = tokenByValue.get(fold(s.value));
            if (existing != null) return existing;
            if (caseId == null) {
                String token = "[" + s.kind + "_" + (last.getOrDefault(s.kind, 0) + 1) + "]";
                remember(token, s.value);
                return token;
            }
            return tx.execute(x -> {
                // Un único asignador de códigos por expediente a la vez.
                db.maps("select pg_advisory_xact_lock(hashtextextended(:c, 7))", "c", "anon:" + caseId);
                load();
                String again = tokenByValue.get(fold(s.value));
                if (again != null) return again;
                String token = "[" + s.kind + "_" + (last.getOrDefault(s.kind, 0) + 1) + "]";
                db.run("insert into anonymization_mappings (case_id, token, kind, value_enc, value_hmac) values (:c, :t, :k, :v, :h)", "c", caseId, "t", token, "k", s.kind, "v", crypto.encryptText(s.value), "h", crypto.sign("anon:" + fold(s.value)));
                remember(token, s.value);
                return token;
            });
        }

        public synchronized String reveal(String text) {
            if (text == null) return null;
            return TOKEN.matcher(text).replaceAll(m -> Matcher.quoteReplacement(valueByToken.getOrDefault(m.group(), m.group())));
        }

        @SuppressWarnings("unchecked")
        public Object revealAll(Object o) {
            return switch (o) {
                case String s -> reveal(s);
                case Map<?, ?> m -> {
                    Map<String, Object> out = new LinkedHashMap<>();
                    ((Map<String, Object>) m).forEach((k, v) -> out.put(k, revealAll(v)));
                    yield out;
                }
                case List<?> l -> l.stream().map(this::revealAll).toList();
                case null -> null;
                default -> o;
            };
        }

        public int replaced() {
            return replaced;
        }
    }
}
