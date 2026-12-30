package es.folio.unit;

import static org.assertj.core.api.Assertions.assertThat;

import es.folio.billing.FiscalRecord;
import es.folio.billing.Money;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;

class MoneyTest {
    static BigDecimal d(String s) {
        return new BigDecimal(s);
    }

    @Test
    void suplidosFueraDeBaseIvaEIrpf() {
        var t = Money.totals(List.of(Money.line("HONORARIOS", "a", d("2"), d("150"), d("10"), d("21")), Money.line("GASTO", "b", d("1"), d("50"), null, d("10")), Money.line("SUPLIDO", "c", d("1"), d("90"), null, d("21"))), d("15"));
        assertThat(t.subtotal()).isEqualByComparingTo("320.00");
        assertThat(t.vat()).isEqualByComparingTo("61.70");
        assertThat(t.irpf()).isEqualByComparingTo("48.00");
        assertThat(t.disbursements()).isEqualByComparingTo("90.00");
        assertThat(t.total()).isEqualByComparingTo("423.70");
        assertThat(t.vatGroups()).hasSize(2);
    }

    @Test
    void ivaSobreBaseAgregadaNoPorLinea() {
        var l = Money.line("HONORARIOS", "a", d("1"), d("0.12"), null, d("21"));
        // Por línea serían 3 × 0,03 = 0,09; sobre la base agregada, 0,36 × 21 % = 0,08.
        assertThat(Money.totals(List.of(l, l, l), null).vat()).isEqualByComparingTo("0.08");
    }

    @Test
    void redondeoMedioHaciaArriba() {
        assertThat(Money.pct(d("10.50"), d("21"))).isEqualByComparingTo("2.21");
        assertThat(Money.eur(d("1234567.5"))).isEqualTo("1.234.567,50 €");
        assertThat(Money.eur(d("1234.5"))).isEqualTo("1.234,50 €");
    }

    /** Ejemplo oficial de la AEAT para la huella del registro de alta. */
    @Test
    void huellaIgualAlEjemploDeLaAeat() {
        var r = new FiscalRecord("89890001K", "12345678/G33", LocalDate.of(2024, 1, 1), "F1", d("12.35"), d("123.45"), "", OffsetDateTime.parse("2024-01-01T19:20:30+01:00"));
        assertThat(r.hash()).isEqualTo("3C464DAF61ACB827C65FDA19F352A4E3BDC2C640E9E9FC4CC058073F38F12F60");
    }
}
