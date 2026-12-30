package es.folio.agenda;

import es.folio.common.Dates;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.Month;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Cálculo de vencimientos a partir de reglas declaradas en base de datos. No contiene plazos: solo el
 * modo de contarlos (LEC 130, 131, 133, 135.5, 151.2 y 162.2; LOPJ 182 a 185; LJCA 128.2; Ley 39/2015 art. 30).
 * Cada paso queda descrito para que quien confirma pueda comprobarlo.
 */
public final class DeadlineCalculator {
    private DeadlineCalculator() {}

    public enum Mode { DIRECTA, LEXNET_ACCESO, LEXNET_SIN_ACCESO, PROCURADORES }

    public record Rule(String name, String jurisdiction, int quantity, String unit, boolean augustExcluded, boolean christmasExcluded, boolean weekendsExcluded, boolean graceNextDay, String legalBasis) {}

    /** years: años con calendario oficial cargado. local: se han elegido fiestas locales. */
    public record Calendar(Map<LocalDate, String> holidays, Set<Integer> years, boolean local) {}

    public record Result(LocalDate receivedOn, LocalDate notifiedOn, LocalDate startsOn, LocalDate dueOn, LocalDate graceOn, List<String> steps, List<String> excluded, List<String> warnings) {}

    public static Result calculate(Rule r, LocalDate received, Mode mode, Calendar cal) {
        return new Run(r, cal).go(received, mode);
    }

    private static final class Run {
        private final Rule rule;
        private final Calendar cal;
        private final boolean procedural;
        private final List<String> steps = new ArrayList<>();
        private final List<String> excluded = new ArrayList<>();
        private final Set<String> warnings = new java.util.LinkedHashSet<>();
        private final Set<Integer> missing = new TreeSet<>();

        Run(Rule rule, Calendar cal) {
            this.rule = rule;
            this.cal = cal;
            procedural = !"ADMINISTRATIVO".equals(rule.jurisdiction);
        }

        Result go(LocalDate received, Mode mode) {
            LocalDate notified = notified(received, mode);
            boolean byDays = "DIAS_HABILES".equals(rule.unit);
            LocalDate start = byDays ? nextWorking(notified, true) : notified.plusDays(1);
            LocalDate due = byDays ? byWorkingDays(notified, start) : byCalendar(notified);
            LocalDate grace = null;
            if (rule.graceNextDay) {
                grace = nextWorking(due, false);
                steps.add("Presentación admisible hasta las 15:00 del día hábil siguiente, " + Dates.es(grace) + " (LEC 135.5). Es un margen excepcional: el vencimiento sigue siendo el " + Dates.es(due) + ".");
            }
            if (!missing.isEmpty()) warnings.add("No hay calendario oficial cargado para " + join(missing) + ": no se han descontado sus fiestas nacionales ni autonómicas.");
            if (!cal.local && rule.weekendsExcluded) warnings.add("No se ha elegido un calendario local: no se han descontado las fiestas del municipio donde radica el órgano.");
            return new Result(received, notified, start, due, grace, steps, excluded, List.copyOf(warnings));
        }

        private LocalDate notified(LocalDate received, Mode mode) {
            switch (mode) {
                case LEXNET_SIN_ACCESO -> {
                    LocalDate d = received;
                    for (int i = 0; i < 3; i++) d = nextWorking(d, false);
                    steps.add("Puesta a disposición el " + Dates.es(received) + " sin acceso al contenido: se entiende notificada al transcurrir tres días, el " + Dates.es(d) + " (LEC 162.2).");
                    warnings.add("Los tres días del art. 162.2 LEC se han contado como hábiles. Si el órgano los cuenta como naturales, el vencimiento sería anterior.");
                    return d;
                }
                case PROCURADORES -> {
                    LocalDate d = nextWorking(received, false);
                    steps.add("Recibida por el servicio de procuradores el " + Dates.es(received) + ": se tiene por realizada el siguiente día hábil, " + Dates.es(d) + " (LEC 151.2).");
                    warnings.add("Si la recepción fue después de las 15:00, se entiende hecha al día siguiente hábil: introduzca esa fecha.");
                    return d;
                }
                default -> {
                    steps.add((mode == Mode.LEXNET_ACCESO ? "Acceso al contenido en LexNET el " : "Notificación practicada el ") + Dates.es(received) + ".");
                    if (reason(received, false) != null) warnings.add("La notificación tiene fecha inhábil (" + reason(received, false) + "). Se ha contado desde esa fecha por prudencia: compruebe si debe entenderse hecha el siguiente día hábil.");
                    return received;
                }
            }
        }

        private LocalDate byWorkingDays(LocalDate notified, LocalDate start) {
            steps.add("El cómputo empieza el día siguiente hábil, " + Dates.es(start) + (procedural ? " (LEC 133.1)." : " (Ley 39/2015, art. 30.3)."));
            LocalDate d = start;
            int n = 1;
            Range skipped = new Range();
            while (n < rule.quantity) {
                d = d.plusDays(1);
                String why = reason(d, false);
                if (why == null) {
                    skipped.flush();
                    n++;
                } else skipped.add(d, why);
            }
            skipped.flush();
            steps.add("Se cuentan " + rule.quantity + (rule.quantity == 1 ? " día" : " días") + (rule.weekendsExcluded ? " hábiles" : "") + ": vence el " + Dates.es(d) + ".");
            if (!rule.weekendsExcluded) warnings.add("Se cuentan todos los días, incluidos sábados, domingos y festivos (LECrim 201), por prudencia.");
            return d;
        }

        private LocalDate byCalendar(LocalDate notified) {
            LocalDate base = notified;
            if (rule.augustExcluded && notified.getMonth() == Month.AUGUST) {
                base = LocalDate.of(notified.getYear(), 8, 31);
                warnings.add("Notificada en agosto: se cuenta desde el 31 de agosto. Es un criterio discutido; compruebe el que sigue el órgano.");
            }
            LocalDate due = add(base, 0);
            if (rule.augustExcluded) {
                int extra = 0;
                for (int y = base.getYear(); y <= due.getYear(); y++) {
                    LocalDate firstOfAugust = LocalDate.of(y, 8, 1);
                    if (firstOfAugust.isAfter(base) && !firstOfAugust.isAfter(due)) {
                        extra++;
                        due = add(base, extra);
                    }
                }
                if (extra > 0) excluded.add("Agosto no computa (LJCA 128.2): el plazo se alarga " + extra + (extra == 1 ? " mes." : " meses."));
            }
            String unit = switch (rule.unit) {
                case "MESES" -> rule.quantity == 1 ? " mes" : " meses";
                case "ANIOS" -> rule.quantity == 1 ? " año" : " años";
                default -> rule.quantity == 1 ? " día natural" : " días naturales";
            };
            steps.add("DIAS_NATURALES".equals(rule.unit) ? "Se cuentan " + rule.quantity + unit + " desde el día siguiente: " + Dates.es(due) + "."
                    : "Se cuentan " + rule.quantity + unit + " de fecha a fecha: " + Dates.es(due) + (procedural ? " (LEC 133.3)." : " (Ley 39/2015, art. 30.4)."));
            String why = reason(due, true);
            if (why != null) {
                LocalDate moved = due;
                while (reason(moved, true) != null) moved = moved.plusDays(1);
                steps.add("El último día es inhábil (" + why + "): se prorroga al siguiente hábil, " + Dates.es(moved) + (procedural ? " (LEC 133.4)." : " (Ley 39/2015, art. 30.5)."));
                due = moved;
            }
            return due;
        }

        private LocalDate add(LocalDate base, int extraMonths) {
            return switch (rule.unit) {
                case "MESES" -> base.plusMonths((long) rule.quantity + extraMonths);
                case "ANIOS" -> base.plusYears(rule.quantity).plusMonths(extraMonths);
                default -> base.plusDays(rule.quantity).plusMonths(extraMonths);
            };
        }

        private LocalDate nextWorking(LocalDate d, boolean trace) {
            Range skipped = new Range();
            LocalDate x = d.plusDays(1);
            while (true) {
                String why = reason(x, false);
                if (why == null) break;
                if (trace) skipped.add(x, why);
                x = x.plusDays(1);
            }
            skipped.flush();
            return x;
        }

        /**
         * Motivo por el que un día no cuenta, o null si es hábil. En los plazos por meses, el último día
         * procesal también es inhábil en agosto y Navidad aunque el plazo no los descuente.
         */
        private String reason(LocalDate d, boolean lastDay) {
            boolean seasonal = lastDay && procedural;
            if ((rule.augustExcluded || seasonal) && d.getMonth() == Month.AUGUST) return "agosto";
            if ((rule.christmasExcluded || seasonal) && (d.getMonth() == Month.DECEMBER && d.getDayOfMonth() >= 24 || d.getMonth() == Month.JANUARY && d.getDayOfMonth() <= 6)) return "24 de diciembre a 6 de enero";
            if (!rule.weekendsExcluded) return null;
            if (!cal.years.contains(d.getYear())) missing.add(d.getYear());
            if (d.getDayOfWeek() == DayOfWeek.SATURDAY) return "sábado";
            if (d.getDayOfWeek() == DayOfWeek.SUNDAY) return "domingo";
            String h = cal.holidays.get(d);
            return h;
        }

        private static String join(Set<Integer> years) {
            return String.join(", ", years.stream().map(String::valueOf).toList());
        }

        /** Agrupa días consecutivos con el mismo motivo para que la traza sea legible. */
        private final class Range {
            private LocalDate from;
            private LocalDate to;
            private String why;

            void add(LocalDate d, String reason) {
                String r = reason.equals("sábado") || reason.equals("domingo") ? "fin de semana" : reason;
                if (r.equals(why)) to = d;
                else {
                    flush();
                    from = to = d;
                    why = r;
                }
            }

            void flush() {
                if (from != null) excluded.add((from.equals(to) ? Dates.es(from) : Dates.es(from) + " a " + Dates.es(to)) + ": " + why);
                from = null;
                why = null;
            }
        }
    }
}
