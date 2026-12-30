package es.folio.ai;

import es.folio.common.ApiException;
import es.folio.common.Dates;
import es.folio.common.Json;
import es.folio.security.Auth;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

/**
 * Modo local: sin modelo generativo. Reconoce peticiones frecuentes, consulta los datos reales con las
 * mismas herramientas y permisos, y de los documentos devuelve frases literales con su cita.
 */
@Component
class LocalAssistant {
    private static final Pattern REF = Pattern.compile("\\b(\\d{4}/\\d{2,6})\\b");
    private static final Pattern DATE = Pattern.compile("\\b(\\d{1,2})[/-](\\d{1,2})(?:[/-](\\d{4}))?\\b");
    private static final Pattern MINUTES = Pattern.compile("(\\d+(?:[,.]\\d+)?)\\s*(minutos?|min|horas?|h)\\b");
    private static final List<String> DAYS = List.of("lunes", "martes", "miercoles", "jueves", "viernes", "sabado", "domingo");

    String answer(String message, ToolRegistry.CaseRef context, AiService.Run run) {
        String m = LegalReader.plain(message);
        Matcher ref = REF.matcher(message);
        String kase = ref.find() ? ref.group(1) : context == null ? null : context.reference();
        try {
            if (m.matches("(?s).*\\b(crea|creame|crear|anade|anadir|apunta|pon|ponme|recuerdame)\\b.*\\b(tarea|recordatorio)\\b.*|(?s)^recuerdame\\b.*")) return task(message, m, kase, run);
            if (m.matches("(?s).*\\b(registra|registrar|imputa|apunta|anota)\\b.*\\d+.*\\b(minutos?|min|horas?|h)\\b.*")) return time(message, m, kase, run);
            if (m.matches("(?s).*\\b(anota|anotar|registra|registrar|apunta)\\b.*")) return note(message, kase, run);
            if (m.matches("(?s).*\\b(responder|respondidos?|respuesta|contestar|contestados?)\\b.*") && m.matches("(?s).*\\b(clientes?|mensajes?|correos?|whatsapps?|comunicaciones|conversaciones)\\b.*")) return unanswered(kase, run);
            if (m.matches("(?s).*\\b(faltan?|falta por|pendientes? de (aportar|recibir|entregar)|sin justificante)\\b.*") && m.matches("(?s).*\\b(document\\w*|papeles|justificantes?|aportar|recibir|entregar)\\b.*")) return missing(kase, run);
            if (happened(m)) return activity(m, kase, run);
            if (inDocument(m)) return documents(message, kase, run);
            if (m.matches("(?s).*\\b(plazos?|vencimientos?|vence[n]?)\\b.*") && !m.contains("document") && !m.contains("sentencia") && !m.contains("contrato") && !m.contains("factura")) return deadlines(m, kase, run);
            if (m.matches("(?s).*\\b(tareas?|pendientes? de hacer)\\b.*")) return tasks(kase, run);
            if (m.matches("(?s).*\\b(agenda|citas?|reunion(es)?|senalamientos?|vistas?)\\b.*")) return agenda(m, run);
            if (m.matches("(?s).*\\b(facturas?|cobros?|cobrar|impagad[oa]s?|deben?)\\b.*") && !m.contains("document")) return invoices(m, kase, run);
            if (kase != null && m.matches("(?s).*\\b(estado|situacion|resumen|resume|resumir|como va)\\b.*") && !m.contains("document")) return status(kase, run);
            if (m.matches("(?s).*\\b(clientes?)\\b.*") && kase == null) return clients(message, run);
            if (m.matches("(?s).*\\b(expedientes?|asuntos?)\\b.*") && kase == null) return cases(message, run);
            return documents(message, kase, run);
        } catch (ApiException e) {
            return e.getMessage() + ".";
        }
    }

    /** «¿Qué ha pasado…?», «últimas actuaciones», «novedades». «Pasado mañana» no cuenta. */
    private static boolean happened(String m) {
        return m.matches("(?s).*\\b(actuaciones|bitacora|novedades|movimientos|ultima actividad|actividad reciente)\\b.*") || m.replace("pasado manana", "").matches("(?s).*\\bque (se )?(ha |han |habia )?(ocurrio|ocurrido|paso|pasado|sucedio|sucedido|hizo|hecho|hemos hecho)\\b.*");
    }

    /** Pregunta por el contenido de un papel concreto, aunque hable de plazos o de importes: «¿qué plazo da el decreto?». */
    static boolean inDocument(String m) {
        return m.matches("(?s).*\\b(dicen?|consta|constan|da|dan|fija|fijan|establecen?|senalan?|recogen?|indican?|pacta|pactan|pacto|preve|preven|exige|segun|figura)\\b.*")
                && m.matches("(?s).*\\b(contratos?|sentencias?|decretos?|autos?|demandas?|contestacion|resolucion(es)?|escritos?|cartas?|documentos?|clausulas?|informes?|actas?|convenios?|poder(es)?|nominas?|certificacion(es)?|requerimientos?|notificacion(es)?|escrituras?|encargos?)\\b.*");
    }

    private static final Pattern LAST_DAYS = Pattern.compile("\\bultimos? (\\d{1,3}) dias\\b");

    /** Primer día del periodo que se menciona, o nulo si no se menciona ninguno. */
    static LocalDate since(String m) {
        LocalDate today = LocalDate.now();
        Matcher d = LAST_DAYS.matcher(m);
        if (d.find()) return today.minusDays(Integer.parseInt(d.group(1)));
        if (m.matches("(?s).*\\b(este mes|mes actual)\\b.*")) return today.withDayOfMonth(1);
        if (m.matches("(?s).*\\besta semana\\b.*")) return today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        if (m.matches("(?s).*\\bhoy\\b.*")) return today;
        if (m.matches("(?s).*\\bayer\\b.*")) return today.minusDays(1);
        if (m.contains("trimestre")) return today.minusMonths(3);
        if (m.matches("(?s).*\\bmes(es)?\\b.*")) return today.minusMonths(1);
        if (m.contains("semana")) return today.minusDays(7);
        if (m.matches("(?s).*\\bano\\b.*")) return today.minusYears(1);
        return null;
    }

    private String activity(String m, String kase, AiService.Run run) {
        LocalDate from = since(m);
        LocalDate to = m.matches("(?s).*\\bayer\\b.*") ? from : LocalDate.now();
        JsonNode l = data(run.call("consultar_actividad", args("expediente", kase, "desde", from == null ? null : from.toString(), "hasta", to.toString())));
        String where = (kase == null ? " en sus expedientes" : " en " + kase) + (from == null ? "" : from.equals(to) ? " el " + Dates.es(from) : " desde el " + Dates.es(from));
        if (l.isEmpty()) return "No consta ninguna actuación" + where + ".";
        List<String> out = new ArrayList<>();
        for (JsonNode a : l) {
            if (out.size() == (from == null ? 10 : 25)) break;
            out.add("- " + day(a.path("fecha")) + ": " + a.path("actuacion").asString() + (kase == null ? " (" + a.path("expediente").asString() + ")" : ""));
        }
        return (from == null ? "Últimas actuaciones" : "Actuaciones") + where + ":\n" + String.join("\n", out) + (kase == null ? "\n\nPara ver solo un asunto, indique su referencia." : "");
    }

    private String unanswered(String kase, AiService.Run run) {
        JsonNode l = data(run.call("mensajes_sin_responder", args("expediente", kase)));
        if (l.isEmpty()) return "Ningún cliente espera respuesta" + (kase == null ? "." : " en " + kase + ".");
        List<String> out = new ArrayList<>();
        for (JsonNode t : l) out.add("- " + (t.path("cliente").isNull() ? "Sin cliente asociado" : t.path("cliente").asString()) + ": «" + t.path("asunto").asString() + "»" + (t.path("expediente").isNull() ? "" : " (" + t.path("expediente").asString() + ")") + ". Último mensaje, el " + day(t.path("ultimo_mensaje")));
        return "Esperan respuesta del despacho:\n" + String.join("\n", out);
    }

    private String missing(String kase, AiService.Run run) {
        JsonNode l = data(run.call("documentacion_pendiente", args("expediente", kase)));
        String note = "\n\nEs lo que consta como pendiente. Folio no sabe qué documentos exige cada asunto: compruébelo.";
        if (l.isEmpty()) return "No consta documentación pendiente" + (kase == null ? "." : " en " + kase + ".") + note;
        List<String> out = new ArrayList<>();
        for (JsonNode x : l) out.add("- " + x.path("que").asString() + ": " + x.path("detalle").asString() + (kase == null ? " (" + x.path("expediente").asString() + ")" : "") + (x.path("que").asString().startsWith("Tarea") && !x.path("fecha").isNull() ? ", para el " + day(x.path("fecha")) : ""));
        return "Documentación pendiente" + (kase == null ? "" : " en " + kase) + ":\n" + String.join("\n", out) + note;
    }

    /** Lo que queda de la pregunta al quitar las palabras que no identifican nada: un nombre, un NIF, un asunto. */
    private static String subject(String message, String extra) {
        return message.replaceAll("(?iu)[¿?¡!.,;:]|(?<![\\p{L}\\d])(?:busca|buscar|búscame|muestra|muéstrame|dame|dime|enséñame|lista|listar|ver|quiero|necesito|cuáles|cuales|cuál|cual|cuántos|cuantos|qué|que|quién|quien|son|es|están|estan|está|esta|estoy|hay|tengo|tiene|tenemos|llevo|lleva|llevamos|mis|mi|mío|míos|nuestros?|todos|todas|el|la|los|las|lo|al|del|de|con|sobre|en|un|una|y|a|por|para|me|se|ahora|actualmente|pendientes?|algún|algun|alguno|curso|" + extra + ")(?![\\p{L}\\d])", " ").replaceAll("\\s+", " ").trim();
    }

    private static JsonNode data(Object o) {
        return Json.read(Json.write(o));
    }

    private static Map<String, Object> args(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) if (kv[i + 1] != null) m.put((String) kv[i], kv[i + 1]);
        return m;
    }

    private static String day(JsonNode n) {
        return n.isNull() || n.isMissingNode() ? "sin fecha" : Dates.es(LocalDate.parse(n.asString()));
    }

    /** Interpreta «mañana», «el viernes», «15/09». */
    static LocalDate date(String m) {
        Matcher d = DATE.matcher(m);
        while (d.find()) {
            try {
                LocalDate x = LocalDate.of(d.group(3) == null ? LocalDate.now().getYear() : Integer.parseInt(d.group(3)), Integer.parseInt(d.group(2)), Integer.parseInt(d.group(1)));
                return d.group(3) == null && x.isBefore(LocalDate.now()) ? x.plusYears(1) : x;
            } catch (java.time.DateTimeException e) {
                // No era una fecha: por ejemplo, una referencia.
            }
        }
        if (m.contains("pasado manana")) return LocalDate.now().plusDays(2);
        if (m.matches("(?s).*\\b(para|de|hasta|antes de) manana\\b.*|(?s).*\\bmanana\\b.*")) return LocalDate.now().plusDays(1);
        if (m.matches("(?s).*\\bhoy\\b.*")) return LocalDate.now();
        for (int i = 0; i < 7; i++) if (m.matches("(?s).*\\b" + DAYS.get(i) + "\\b.*")) return LocalDate.now().with(TemporalAdjusters.next(DayOfWeek.of(i + 1)));
        return null;
    }

    private String task(String message, String m, String kase, AiService.Run run) {
        String title = message.replaceAll("(?isu)^.*?\\b(?:tarea|recordatorio|recu[eé]rdame)\\b\\s*(?:urgente\\s*)?(?:para|de|que|:)?\\s*", "")
                .replaceAll("(?iu)\\s*,?\\s*(?:en|del|para)\\s+(?:el\\s+)?(?:expediente\\s+)?\\d{4}/\\d{2,6}", "")
                .replaceAll("(?iu)\\s*,?\\s*(?:para|antes de|hasta)?\\s*(?:el\\s+)?(?:próximo\\s+)?(?:pasado mañana|mañana|hoy|lunes|martes|miércoles|miercoles|jueves|viernes|sábado|sabado|domingo|(?:día\\s+)?\\d{1,2}[/-]\\d{1,2}(?:[/-]\\d{4})?)\\s*[.]?\\s*$", "").replaceAll("[\\s.]+$", "").trim();
        if (title.length() < 3) return "Dígame qué hay que hacer. Por ejemplo: «crea una tarea para llamar al procurador el viernes».";
        title = Character.toUpperCase(title.charAt(0)) + title.substring(1);
        LocalDate due = date(m.replaceAll("\\d{4}/\\d{2,6}", ""));
        run.call("crear_tarea", args("titulo", title.length() > 240 ? title.substring(0, 240) : title, "expediente", kase, "vence", due == null ? null : due.toString(), "prioridad", m.contains("urgente") ? "URGENTE" : null));
        return "He preparado la tarea. Revísela y confírmela para que se cree.";
    }

    private String time(String message, String m, String kase, AiService.Run run) {
        if (kase == null) return "Indique el expediente, por ejemplo 2026/001.";
        Matcher t = MINUTES.matcher(m);
        if (!t.find()) return "Indique el tiempo, por ejemplo «90 minutos».";
        double n = Double.parseDouble(t.group(1).replace(',', '.'));
        int minutes = (int) Math.round(t.group(2).startsWith("h") ? n * 60 : n);
        String activity = message.replaceAll("(?isu)^.*?\\d+(?:[,.]\\d+)?\\s*(?:minutos?|min|horas?|h)\\b\\s*(?:de|a|por|en)?\\s*", "").replaceAll("(?iu)\\s*(?:en|del)\\s+(?:el\\s+)?(?:expediente\\s+)?\\d{4}/\\d{2,6}.*$", "").replaceAll("[\\s.]+$", "").trim();
        run.call("registrar_horas", args("expediente", kase, "minutos", minutes, "actividad", activity.length() < 3 || REF.matcher(activity).find() ? "Gestión" : Character.toUpperCase(activity.charAt(0)) + activity.substring(1)));
        return "He preparado el registro de horas. Confírmelo para guardarlo.";
    }

    private String note(String message, String kase, AiService.Run run) {
        if (kase == null) return "Indique en qué expediente quiere anotarlo, por ejemplo 2026/001.";
        String text = message.replaceAll("(?isu)^.*?\\b(?:anota|anotar|registra|registrar|apunta)\\b\\s*(?:que|una actuación|una actuacion|una nota)?\\s*:?\\s*", "").replaceAll("(?iu)^en\\s+(?:el\\s+)?(?:expediente\\s+)?\\d{4}/\\d{2,6}\\s*(?:que|:)?\\s*", "").replaceAll("(?iu)\\s*en\\s+(?:el\\s+)?(?:expediente\\s+)?\\d{4}/\\d{2,6}\\s*[.]?\\s*$", "").trim();
        if (text.length() < 3) return "Dígame qué quiere anotar.";
        String p = LegalReader.plain(text);
        String type = p.contains("llam") ? "LLAMADA" : p.contains("reunion") || p.contains("reunid") ? "REUNION" : p.contains("correo") || p.contains("email") ? "CORREO" : p.contains("present") ? "PRESENTACION" : "GESTION";
        text = Character.toUpperCase(text.charAt(0)) + text.substring(1);
        run.call("registrar_actuacion", args("expediente", kase, "titulo", text.length() > 120 ? text.substring(0, 120) + "…" : text, "descripcion", text.length() > 120 ? text : null, "tipo", type));
        return "He preparado la anotación para la bitácora. Confírmela para guardarla.";
    }

    private String deadlines(String m, String kase, AiService.Run run) {
        LocalDate to = m.contains("semana") ? LocalDate.now().plusDays(7) : m.contains("hoy") ? LocalDate.now() : m.contains("mes") ? LocalDate.now().plusDays(31) : null;
        JsonNode l = data(run.call("consultar_plazos", args("expediente", kase, "hasta", to == null ? null : to.toString())));
        if (l.isEmpty()) return "No hay plazos abiertos" + (kase == null ? "" : " en " + kase) + (to == null ? "" : " hasta el " + Dates.es(to)) + ".";
        List<String> next = new ArrayList<>(), late = new ArrayList<>();
        for (JsonNode d : l) (LocalDate.parse(d.path("vence").asString()).isBefore(LocalDate.now()) ? late : next).add("- " + day(d.path("vence")) + ": " + d.path("plazo").asString() + (kase == null ? " (" + d.path("expediente").asString() + ")" : "") + (d.path("estado").asString().equals("PROPUESTO") ? ". Sin confirmar" : ""));
        String where = (kase == null ? "" : " en " + kase) + (to == null ? "" : " hasta el " + Dates.es(to));
        String text = next.isEmpty() ? "No hay plazos por vencer" + where + "." : (next.size() == 1 ? "Hay un plazo abierto" : "Hay " + next.size() + " plazos abiertos") + where + ":\n" + String.join("\n", next);
        return late.isEmpty() ? text : text + "\n\nVencidos y sin cerrar:\n" + String.join("\n", late);
    }

    private String tasks(String kase, AiService.Run run) {
        JsonNode l = data(run.call("consultar_tareas", args("expediente", kase, "solo_mias", kase == null ? true : null)));
        if (l.isEmpty()) return kase == null ? "No tiene tareas abiertas." : "No hay tareas abiertas en " + kase + ".";
        List<String> out = new ArrayList<>();
        for (JsonNode t : l) out.add("- " + t.path("tarea").asString() + (t.path("vence").isNull() ? "" : ", para el " + day(t.path("vence"))) + (t.path("asignada_a").isNull() || kase == null ? "" : ". " + t.path("asignada_a").asString()));
        return (kase == null ? "Sus tareas abiertas:\n" : "Tareas abiertas en " + kase + ":\n") + String.join("\n", out);
    }

    private String agenda(String m, AiService.Run run) {
        LocalDate d = date(m);
        LocalDate from = d == null ? LocalDate.now() : d;
        LocalDate to = d == null ? from.plusDays(7) : d;
        JsonNode l = data(run.call("consultar_agenda", args("desde", from.toString(), "hasta", to.toString())));
        String when = d == null ? "los próximos siete días" : "el " + Dates.es(d);
        if (l.isEmpty()) return "No hay nada en la agenda para " + when + ".";
        List<String> out = new ArrayList<>();
        for (JsonNode i : l) out.add("- " + day(i.path("dia")) + (i.path("hora").isNull() ? "" : " " + i.path("hora").asString()) + ": " + i.path("titulo").asString() + (i.path("expediente").isNull() ? "" : " (" + i.path("expediente").asString() + ")"));
        return "En la agenda para " + when + ":\n" + String.join("\n", out);
    }

    private String invoices(String m, String kase, AiService.Run run) {
        boolean overdue = m.contains("vencid") || m.contains("impagad");
        JsonNode l = data(run.call("consultar_facturas", args("expediente", kase, "estado", overdue ? "VENCIDA" : null)));
        java.math.BigDecimal pending = java.math.BigDecimal.ZERO;
        List<String> out = new ArrayList<>();
        for (JsonNode i : l) {
            if (!i.path("estado").asString().equals("BORRADOR")) pending = pending.add(i.path("pendiente").decimalValue());
            out.add("- " + i.path("factura").asString() + ", " + i.path("cliente").asString() + ": " + es.folio.billing.Money.eur(i.path("total").decimalValue()) + ", " + i.path("estado").asString().toLowerCase());
        }
        if (out.isEmpty()) return overdue ? "No hay facturas vencidas." : "No hay facturas" + (kase == null ? "." : " en " + kase + ".");
        return "Pendiente de cobro en estas facturas: " + es.folio.billing.Money.eur(pending) + ".\n" + String.join("\n", out);
    }

    private String status(String kase, AiService.Run run) {
        JsonNode k = data(run.call("consultar_expediente", args("expediente", kase))).path("expediente");
        StringBuilder b = new StringBuilder(kase + ", «" + k.path("title").asString() + "», de " + k.path("clientName").asString() + ". Estado: " + k.path("statusName").asString() + ".");
        if (!k.path("court").isNull()) b.append(" Se tramita ante ").append(k.path("court").asString()).append(".");
        JsonNode acts = Auth.can("cases.content") ? data(run.call("consultar_bitacora", args("expediente", kase))) : Json.read("[]");
        if (!acts.isEmpty()) {
            b.append("\n\nÚltimas actuaciones:");
            for (int i = 0; i < Math.min(4, acts.size()); i++) b.append("\n- ").append(day(Json.read("\"" + acts.get(i).path("occurredAt").asString().substring(0, 10) + "\""))).append(": ").append(acts.get(i).path("title").asString());
        }
        if (Auth.can("deadlines.read")) b.append("\n\n").append(deadlines("", kase, run));
        return b.append("\n\nEl modo local no valora el asunto: muestra lo que consta.").toString();
    }

    private String clients(String message, AiService.Run run) {
        String q = subject(message, "datos|clientes?|llamad[oa]s?|teléfono|correo");
        JsonNode l = data(run.call("buscar_clientes", args("texto", q.isEmpty() ? null : q)));
        if (l.isEmpty()) return q.isEmpty() ? "No hay clientes." : "No hay ningún cliente que coincida con «" + q + "».";
        List<String> out = new ArrayList<>();
        for (JsonNode c : l) out.add("- " + c.path("displayName").asString() + (c.path("taxId").isNull() ? "" : ", " + c.path("taxId").asString()) + ". Expedientes abiertos: " + c.path("openCases").asInt());
        return "Clientes encontrados:\n" + String.join("\n", out) + (l.size() == 25 ? "\nSolo se muestran 25: añada un nombre o un NIF." : "");
    }

    private String cases(String message, AiService.Run run) {
        String m = LegalReader.plain(message);
        boolean mine = m.matches("(?s).*\\b(tengo|mis|mios?|llevo)\\b.*"), closed = m.contains("cerrad");
        String q = subject(message, "expedientes?|asuntos?|casos?|abiertos?|cerrados?|activos?|vivos?");
        JsonNode l = data(run.call("buscar_expedientes", args("texto", q.isEmpty() ? null : q, "situacion", closed ? "CERRADO" : "ABIERTO", "solo_mios", mine ? true : null)));
        if (l.isEmpty()) return (mine ? "No tiene expedientes " + (closed ? "cerrados" : "abiertos") : "No hay expedientes que coincidan") + (q.isEmpty() ? "." : " con «" + q + "».");
        List<String> out = new ArrayList<>();
        for (JsonNode c : l) out.add("- " + c.path("reference").asString() + ", " + c.path("title").asString() + ". " + c.path("clientName").asString() + ". " + c.path("statusName").asString() + (c.path("nextDeadline").isNull() || c.path("nextDeadline").isMissingNode() ? "" : ". Próximo plazo: " + day(c.path("nextDeadline"))));
        String more = l.size() == 25 ? "\nSolo se muestran los 25 más recientes." : "";
        return (mine ? "Sus expedientes " + (closed ? "cerrados" : "abiertos") : "Expedientes encontrados") + ":\n" + String.join("\n", out) + more;
    }

    /** Respuesta extractiva: frases literales, nunca una afirmación propia. */
    @SuppressWarnings("unchecked")
    private String documents(String message, String kase, AiService.Run run) {
        List<AiService.Source> l = (List<AiService.Source>) run.call("buscar_en_documentos", args("consulta", message, "expediente", kase));
        record Line(String text, int source, long hits) {}
        List<String> words = Retriever.words(message);
        List<Line> lines = new ArrayList<>();
        for (AiService.Source s : l) for (String q : Retriever.sentences(s.quote(), message, 2)) lines.add(new Line(q, s.n(), Retriever.hits(q, words)));
        // Solo las que más se acercan a la pregunta: una coincidencia suelta no responde a nada.
        long best = lines.stream().mapToLong(Line::hits).max().orElse(0);
        List<String> out = lines.stream().filter(x -> x.hits * 2 > best).sorted(java.util.Comparator.comparingLong(Line::hits).reversed()).limit(4).map(x -> "- «" + (x.text.length() > 320 ? x.text.substring(0, 320) + "…" : x.text) + "» [" + x.source + "]").toList();
        if (out.isEmpty()) return "No he encontrado nada sobre eso en los documentos" + (kase == null ? " a los que tiene acceso." : " de " + kase + ".") + " En modo local puedo buscar texto en documentos y consultar actuaciones, plazos, tareas, agenda, mensajes sin responder, documentación pendiente, clientes, expedientes y facturas, o preparar tareas, anotaciones y horas.";
        return "Esto es lo que consta literalmente en los documentos:\n" + String.join("\n", out);
    }
}
