package es.folio.unit;

import static es.folio.agenda.DeadlineCalculator.calculate;
import static org.assertj.core.api.Assertions.assertThat;

import es.folio.agenda.DeadlineCalculator.Calendar;
import es.folio.agenda.DeadlineCalculator.Mode;
import es.folio.agenda.DeadlineCalculator.Result;
import es.folio.agenda.DeadlineCalculator.Rule;
import java.time.LocalDate;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Vencimientos calculados a mano sobre el calendario de 2026 (Madrid: 2 abr, 2 may; nacionales del BOE). */
class DeadlineCalculatorTest {
    private static final Map<LocalDate, String> H = Map.ofEntries(e("2026-01-01"), e("2026-01-06"), e("2026-04-02"), e("2026-04-03"), e("2026-05-01"), e("2026-05-02"), e("2026-08-15"), e("2026-10-12"), e("2026-11-02"), e("2026-12-07"), e("2026-12-08"), e("2026-12-25"), e("2027-01-01"));
    private static final Calendar CAL = new Calendar(H, Set.of(2026, 2027), true);

    private static Map.Entry<LocalDate, String> e(String d) {
        return Map.entry(LocalDate.parse(d), "festivo");
    }

    private static Rule days(int n) {
        return new Rule("días", "CIVIL", n, "DIAS_HABILES", true, true, true, true, "LEC");
    }

    private static Result run(Rule r, String date, Mode m) {
        return calculate(r, LocalDate.parse(date), m, CAL);
    }

    @Test
    @DisplayName("20 días hábiles con Semana Santa: del 23/03 al 22/04")
    void semanaSanta() {
        // Lunes 23/03. Hábiles: 24-27 (4), 30-31 mar y 1 abr (7), 6-10 (12), 13-17 (17), 20, 21, 22 (20).
        Result r = run(days(20), "2026-03-23", Mode.DIRECTA);
        assertThat(r.startsOn()).isEqualTo("2026-03-24");
        assertThat(r.dueOn()).isEqualTo("2026-04-22");
        assertThat(r.graceOn()).isEqualTo("2026-04-23");
        assertThat(r.excluded()).anyMatch(s -> s.startsWith("02/04/2026"));
        assertThat(r.warnings()).isEmpty();
    }

    @Test
    @DisplayName("Agosto es inhábil: 5 días desde el 29/07 vencen el 03/09")
    void agosto() {
        // Miércoles 29/07. Hábiles: 30 y 31 jul (2), 1, 2 y 3 sep (5).
        assertThat(run(days(5), "2026-07-29", Mode.DIRECTA).dueOn()).isEqualTo("2026-09-03");
    }

    @Test
    @DisplayName("Actuación urgente: agosto cuenta")
    void urgente() {
        // 30, 31 jul, 3, 4 y 5 ago.
        Rule r = new Rule("urgente", "CIVIL", 5, "DIAS_HABILES", false, false, true, true, "LEC 131");
        assertThat(run(r, "2026-07-29", Mode.DIRECTA).dueOn()).isEqualTo("2026-08-05");
    }

    @Test
    @DisplayName("Del 24 de diciembre al 6 de enero no corre")
    void navidad() {
        // Martes 22/12. Hábiles: 23 dic (1), 7 y 8 ene (3), 11 y 12 ene (5).
        assertThat(run(days(5), "2026-12-22", Mode.DIRECTA).dueOn()).isEqualTo("2027-01-12");
    }

    @Test
    @DisplayName("Procuradores: se tiene por hecha el siguiente hábil")
    void procuradores() {
        // Viernes 09/10: hecha el martes 13 (12 festivo). Cuenta 14, 15, 16, 19 y 20.
        Result r = run(days(5), "2026-10-09", Mode.PROCURADORES);
        assertThat(r.notifiedOn()).isEqualTo("2026-10-13");
        assertThat(r.dueOn()).isEqualTo("2026-10-20");
    }

    @Test
    @DisplayName("LexNET sin acceso: tres días y empieza al siguiente")
    void lexnetSinAcceso() {
        // Lunes 05/10: tres días hábiles 6, 7 y 8. Cuenta 9, 13, 14, 15 y 16.
        Result r = run(days(5), "2026-10-05", Mode.LEXNET_SIN_ACCESO);
        assertThat(r.notifiedOn()).isEqualTo("2026-10-08");
        assertThat(r.dueOn()).isEqualTo("2026-10-16");
        assertThat(r.warnings()).anyMatch(w -> w.contains("162.2"));
    }

    @Test
    @DisplayName("Meses de fecha a fecha, con prórroga si el último día es inhábil")
    void meses() {
        Rule adm = new Rule("alzada", "ADMINISTRATIVO", 1, "MESES", false, false, true, false, "Ley 39/2015");
        assertThat(run(adm, "2026-01-31", Mode.DIRECTA).dueOn()).as("28/02 es sábado").isEqualTo("2026-03-02");
        assertThat(run(adm, "2026-07-10", Mode.DIRECTA).dueOn()).as("agosto es hábil en vía administrativa").isEqualTo("2026-08-10");
        assertThat(run(adm, "2026-07-10", Mode.DIRECTA).graceOn()).isNull();
        Rule civil = new Rule("ordinario", "CIVIL", 1, "MESES", false, false, true, true, "LEC 818");
        assertThat(run(civil, "2026-07-10", Mode.DIRECTA).dueOn()).as("procesal: el último día no puede caer en agosto").isEqualTo("2026-09-01");
    }

    @Test
    @DisplayName("Contencioso: agosto no computa en los dos meses")
    void contencioso() {
        Rule r = new Rule("contencioso", "CONTENCIOSO", 2, "MESES", true, false, true, true, "LJCA 46.1");
        assertThat(run(r, "2026-07-15", Mode.DIRECTA).dueOn()).isEqualTo("2026-10-15");
        assertThat(run(r, "2026-04-15", Mode.DIRECTA).dueOn()).isEqualTo("2026-06-15");
        assertThat(run(r, "2026-06-22", Mode.DIRECTA).dueOn()).isEqualTo("2026-09-22");
        Result inAugust = run(r, "2026-08-10", Mode.DIRECTA);
        assertThat(inAugust.dueOn()).as("31/10 es sábado; 1/11 domingo; 2/11 festivo").isEqualTo("2026-11-03");
        assertThat(inAugust.warnings()).anyMatch(w -> w.contains("discutido"));
    }

    @Test
    @DisplayName("Instrucción penal: se cuentan todos los días y se avisa")
    void penal() {
        Rule r = new Rule("reforma", "PENAL", 3, "DIAS_HABILES", false, false, false, false, "LECrim 211");
        Result x = run(r, "2026-08-14", Mode.DIRECTA);
        assertThat(x.dueOn()).isEqualTo("2026-08-17");
        assertThat(x.warnings()).anyMatch(w -> w.contains("prudencia"));
    }

    @Test
    @DisplayName("Avisa si falta el calendario oficial o el local")
    void avisos() {
        Result r = calculate(days(20), LocalDate.parse("2027-12-15"), Mode.DIRECTA, new Calendar(H, Set.of(2026, 2027), false));
        assertThat(r.warnings()).anyMatch(w -> w.contains("2028")).anyMatch(w -> w.contains("municipio"));
    }

    @Test
    @DisplayName("Notificación en domingo: cuenta desde esa fecha y lo advierte")
    void inhabil() {
        Result r = run(days(3), "2026-06-14", Mode.DIRECTA);
        assertThat(r.dueOn()).isEqualTo("2026-06-17");
        assertThat(r.warnings()).anyMatch(w -> w.contains("inhábil"));
    }
}
