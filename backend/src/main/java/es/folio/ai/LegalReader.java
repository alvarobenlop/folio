package es.folio.ai;

import es.folio.documents.DocumentService.PageText;
import java.text.Normalizer;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Lectura de documentos jurídicos por reglas: cada dato sale literalmente del texto y lleva página y
 * fragmento. No interpreta ni completa: lo que no encuentra, no aparece.
 */
public final class LegalReader {
    private LegalReader() {}

    /** confidence: ALTA (formato inequívoco), MEDIA (por contexto), BAJA (dudoso). */
    public record Finding(String field, String value, Integer page, String quote, String confidence) {}
    public record Hint(String title, Integer quantity, String unit, Integer page, String quote) {}
    public record Reading(String documentType, String summary, List<Finding> findings, List<Hint> deadlines, List<String> obligations, List<String> tasks) {}

    private static final Pattern NIG = Pattern.compile("(?iu)N\\.?\\s?I\\.?\\s?G\\.?\\s{0,5}[:.]?\\s{0,5}(\\d[\\d .-]{15,28}\\d)");
    private static final Pattern PROCEDURE = Pattern.compile("(?iu)((?:procedimiento|juicio|autos|diligencias|ejecuci[oó]n|recurso|rollo|monitorio|verbal|ordinario)[\\p{L} .ºª()-]{0,60}?(?:n[º°.úu]\\S{0,8}\\s{0,5})?)(\\d{1,5}\\s?/\\s?(?:20)?\\d{2})(?!\\s*/)");
    private static final Pattern COURT = Pattern.compile("((?iu:juzgado|audiencia\\s+provincial|audiencia\\s+nacional|tribunal\\s+(?:supremo|superior\\s+de\\s+justicia|de\\s+instancia)|secci[oó]n\\s+(?:civil|penal|social|\\p{L}+))[^\\n]{0,110})");
    private static final Pattern NIF = Pattern.compile("\\b([XYZ]?\\d{7,8}-?[A-Z]|[ABCDEFGHJNPQRSUVW]\\d{7}[0-9A-J])\\b");
    private static final Pattern MONEY = Pattern.compile("(?<!\\d)(\\d{1,3}(?:\\.\\d{3}){1,4}(?:,\\d{1,2})?|\\d{1,12}(?:,\\d{1,2})?)\\s?(?:€|euros?|EUR)\\b?", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern DATE_WORDS = Pattern.compile("(?iu)\\b(\\d{1,2})\\s+de\\s+(enero|febrero|marzo|abril|mayo|junio|julio|agosto|septiembre|setiembre|octubre|noviembre|diciembre)\\s+(?:de|del)\\s+(\\d{4})");
    private static final Pattern DATE_NUM = Pattern.compile("\\b(\\d{1,2})[/.-](\\d{1,2})[/.-](\\d{4})\\b");
    private static final List<String> MONTHS = List.of("enero", "febrero", "marzo", "abril", "mayo", "junio", "julio", "agosto", "septiembre", "octubre", "noviembre", "diciembre");
    private static final Map<String, Integer> NUMBERS = Map.ofEntries(Map.entry("un", 1), Map.entry("uno", 1), Map.entry("dos", 2), Map.entry("tres", 3), Map.entry("cuatro", 4), Map.entry("cinco", 5), Map.entry("seis", 6), Map.entry("siete", 7), Map.entry("ocho", 8), Map.entry("nueve", 9), Map.entry("diez", 10), Map.entry("once", 11), Map.entry("doce", 12),
            Map.entry("quince", 15), Map.entry("veinte", 20), Map.entry("treinta", 30), Map.entry("cuarenta", 40), Map.entry("sesenta", 60), Map.entry("noventa", 90));
    private static final Pattern TERM = Pattern.compile("(?iu)(?:plazo|t[eé]rmino|dentro)\\s+(?:m[aá]ximo\\s+|improrrogable\\s+|com[uú]n\\s+|legal\\s+)?(?:de\\s+)?(?:los\\s+)?(\\d{1,3}|un[oa]?|dos|tres|cuatro|cinco|seis|siete|ocho|nueve|diez|once|doce|quince|veinte|treinta|cuarenta|sesenta|noventa)\\s*(?:\\(\\d{1,3}\\)\\s*)?(d[ií]as?\\s+naturales|d[ií]as?(?:\\s+h[aá]biles)?|mes(?:es)?|años?)");
    private static final Pattern ROLE = Pattern.compile("(?imu)^[ \\t]*(demandante|actora?|parte actora|demandad[oa]|parte demandada|recurrente|recurrid[oa]|ejecutante|ejecutad[oa]|denunciante|investigad[oa]|abogad[oa]|letrad[oa]|procurador[a]?)\\s*[:.-]\\s*(?:D\\.\\s?|D[ªº]\\.?\\s?|Don\\s|Doña\\s|Dña\\.?\\s)?([^\\n]{3,90})");
    private static final Pattern DUTY = Pattern.compile("(?iu)\\b(?:se\\s+requiere|requi[eé]rase|deber[aá]n?\\s|empl[aá]cese|se\\s+emplaza|se\\s+condena|condeno|se\\s+obliga|c[ií]tese)");

    private static final String[][] TYPES = {{"SENTENCIA", "\\bsentencia\\b[^\\n]{0,40}(?:n[º°.úu]|\\d)|\\bfallo\\b"}, {"AUTO", "(?m)^[ \\t]*auto\\b"}, {"DECRETO", "(?m)^[ \\t]*decreto\\b"}, {"PROVIDENCIA", "(?m)^[ \\t]*providencia\\b"},
            {"DILIGENCIA_ORDENACION", "diligencia\\s+de\\s+ordenaci[oó]n"}, {"CEDULA", "c[eé]dula\\s+de\\s+(?:notificaci[oó]n|emplazamiento|citaci[oó]n)"}, {"CONTESTACION", "contestaci[oó]n\\s+a\\s+la\\s+demanda"}, {"DEMANDA", "\\bdemanda\\s+de\\b|formulo?\\s+demanda|interpon\\w+\\s+demanda"},
            {"PODER", "poder\\s+(?:general|especial|notarial)|escritura\\s+de\\s+poder"}, {"CONTRATO", "\\bcontrato\\s+de\\b|\\bcl[aá]usulas\\b"}, {"FACTURA", "\\bfactura\\b[^\\n]{0,20}(?:n[º°.úu]|\\d)"}, {"REQUERIMIENTO", "\\brequerimiento\\b"}};

    public static Reading read(List<PageText> pages) {
        String all = String.join("\n", pages.stream().map(PageText::text).toList());
        String type = type(all);
        List<Finding> f = new ArrayList<>();
        first(pages, NIG, 1, "nig", "ALTA", f);
        for (PageText p : pages) {
            Matcher m = PROCEDURE.matcher(p.text());
            while (m.find()) if (add(f, "procedimiento", m.group(2).replace(" ", ""), p, m, "ALTA")) break;
        }
        first(pages, COURT, 1, "organo", "MEDIA", f);
        for (PageText p : pages) {
            Matcher m = ROLE.matcher(p.text());
            while (m.find()) {
                String role = plain(m.group(1));
                String field = role.startsWith("demandad") || role.equals("parte demandada") || role.startsWith("recurrid") || role.startsWith("ejecutad") || role.startsWith("investigad") ? "parte_demandada"
                        : role.startsWith("abogad") || role.startsWith("letrad") ? "abogado" : role.startsWith("procurador") ? "procurador" : "parte_demandante";
                add(f, field, m.group(2).replaceAll("[,;.]\\s*$", "").trim(), p, m, "MEDIA");
            }
        }
        LocalDate resolution = null;
        for (PageText p : pages) {
            Matcher m = DATE_WORDS.matcher(p.text());
            while (m.find()) {
                LocalDate d = date(Integer.parseInt(m.group(3)), MONTHS.indexOf(m.group(2).toLowerCase(Locale.ROOT).replace("setiembre", "septiembre")) + 1, Integer.parseInt(m.group(1)));
                if (d == null) continue;
                boolean signed = p.text().substring(Math.max(0, m.start() - 40), m.start()).matches("(?isu).*\\ben\\s+[\\p{L} ]{3,30},?\\s*a\\s*$");
                if (resolution == null && signed) {
                    resolution = d;
                    add(f, "fecha_resolucion", d.toString(), p, m, "MEDIA");
                } else add(f, "fecha", d.toString(), p, m, "BAJA");
            }
            m = DATE_NUM.matcher(p.text());
            while (m.find()) {
                LocalDate d = date(Integer.parseInt(m.group(3)), Integer.parseInt(m.group(2)), Integer.parseInt(m.group(1)));
                if (d != null) add(f, "fecha", d.toString(), p, m, "BAJA");
            }
            m = MONEY.matcher(p.text());
            while (m.find()) add(f, "importe", m.group(1) + " €", p, m, "ALTA");
            m = NIF.matcher(p.text());
            while (m.find()) add(f, "nif", m.group(1), p, m, "ALTA");
        }
        List<Hint> hints = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        for (PageText p : pages) {
            Matcher m = TERM.matcher(p.text());
            while (m.find()) {
                String n = plain(m.group(1));
                Integer q = n.matches("\\d+") ? Integer.valueOf(n) : NUMBERS.get(n.equals("una") ? "un" : n);
                String unit = plain(m.group(2));
                String u = unit.startsWith("mes") ? "MESES" : unit.startsWith("ano") ? "ANIOS" : unit.contains("natural") ? "DIAS_NATURALES" : "DIAS_HABILES";
                String quote = around(p.text(), m.start(), m.end());
                if (seen.add(q + u + quote)) hints.add(new Hint(title(quote), q, u, p.page(), quote));
            }
        }
        List<String> duties = new ArrayList<>();
        for (PageText p : pages) {
            Matcher m = DUTY.matcher(p.text());
            for (int from = 0; duties.size() < 12 && m.find(from); ) {
                String d = sentence(p.text(), m.start(), m.end());
                from = d == null ? m.end() : m.start() + Math.max(d.length() - (m.start() - sentenceStart(p.text(), m.start())), m.end() - m.start());
                if (d != null) duties.add(d.replaceAll("\\s+", " ").trim() + " (pág. " + p.page() + ")");
            }
        }
        List<String> tasks = new ArrayList<>();
        hints.forEach(h -> tasks.add("Revisar plazo de " + h.quantity + " " + unit(h.unit, h.quantity) + ": " + h.title.toLowerCase(Locale.ROOT)));
        if ("SENTENCIA".equals(type)) tasks.add("Informar al cliente del fallo y valorar recurso");
        if ("DEMANDA".equals(type)) tasks.add("Preparar la contestación a la demanda");
        return new Reading(type, null, f.stream().limit(80).toList(), hints, duties, tasks.stream().distinct().limit(10).toList());
    }

    public static String unit(String u, int n) {
        return switch (u) {
            case "MESES" -> n == 1 ? "mes" : "meses";
            case "ANIOS" -> n == 1 ? "año" : "años";
            case "DIAS_NATURALES" -> n == 1 ? "día natural" : "días naturales";
            default -> n == 1 ? "día hábil" : "días hábiles";
        };
    }

    private static String title(String quote) {
        String q = plain(quote);
        if (q.contains("contest")) return "Contestación a la demanda";
        if (q.contains("apelacion")) return "Recurso de apelación";
        if (q.contains("reposicion")) return "Recurso de reposición";
        if (q.contains("suplicacion")) return "Recurso de suplicación";
        if (q.contains("reforma")) return "Recurso de reforma";
        if (q.contains("alegaciones")) return "Alegaciones";
        if (q.contains("subsan")) return "Subsanación";
        if (q.contains("oposicion")) return "Oposición";
        return "Plazo señalado en el documento";
    }

    static String type(String text) {
        // El encabezado manda: una sentencia cita demandas, y una cédula cita autos.
        String head = text.substring(0, Math.min(text.length(), 1200));
        for (String scope : List.of(head, text)) for (String[] t : TYPES) if (Pattern.compile(t[1], Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE).matcher(scope).find()) return t[0];
        return "OTRO";
    }

    private static void first(List<PageText> pages, Pattern re, int group, String field, String confidence, List<Finding> out) {
        for (PageText p : pages) {
            Matcher m = re.matcher(p.text());
            if (m.find()) {
                add(out, field, m.group(group).replaceAll("\\s+", " ").trim(), p, m, confidence);
                return;
            }
        }
    }

    private static boolean add(List<Finding> out, String field, String value, PageText p, Matcher m, String confidence) {
        if (out.size() >= 400 || out.stream().anyMatch(x -> x.field.equals(field) && x.value.equals(value))) return false;
        return out.add(new Finding(field, value, p.page(), around(p.text(), m.start(), m.end()), confidence));
    }

    private static int sentenceStart(String t, int at) {
        int a = at;
        while (a > 0 && at - a < 600 && t.charAt(a - 1) != '.' && t.charAt(a - 1) != '\n') a--;
        return a;
    }

    /** La frase que contiene la obligación: hasta el punto, en cuatro líneas como mucho. Con un tope: el documento puede venir preparado para que no termine nunca. */
    private static String sentence(String t, int from, int to) {
        int lines = 0;
        for (int b = to; b < t.length() && b - to < 1200; b++) {
            char c = t.charAt(b);
            if (c == '.') return t.substring(sentenceStart(t, from), b + 1);
            if (c == '\n' && ++lines > 3) return null;
        }
        return null;
    }

    static String around(String t, int from, int to) {
        int a = Math.max(0, from - 60);
        int b = Math.min(t.length(), to + 90);
        while (a > 0 && from - a < 100 && !Character.isWhitespace(t.charAt(a))) a--;
        while (b < t.length() && b - to < 130 && !Character.isWhitespace(t.charAt(b))) b++;
        return t.substring(a, b).replaceAll("\\s+", " ").trim();
    }

    private static LocalDate date(int y, int m, int d) {
        try {
            return LocalDate.of(y, m, d);
        } catch (DateTimeException e) {
            return null;
        }
    }

    public static String plain(String s) {
        return Normalizer.normalize(s.toLowerCase(Locale.ROOT), Normalizer.Form.NFD).replaceAll("\\p{M}", "").trim();
    }
}
