package es.folio.unit;

import static org.assertj.core.api.Assertions.assertThat;

import es.folio.ai.LegalReader;
import es.folio.documents.DocumentService.PageText;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Un plazo que no se lee es un plazo que nadie ve: aquí están las formas en que lo escriben los juzgados. */
class LegalReaderTest {
    private static LegalReader.Reading read(String text) {
        return LegalReader.read(List.of(new PageText(1, text)));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "cabe recurso de apelación en el plazo de VEINTE DÍAS|20|DIAS_HABILES",
        "CABE RECURSO DE APELACIÓN EN EL PLAZO DE VEINTE (20) DÍAS HÁBILES|20|DIAS_HABILES",
        "en el plazo de los cinco días siguientes a su notificación|5|DIAS_HABILES",
        "dentro de los TRES DÍAS siguientes|3|DIAS_HABILES",
        "en el término de diez días|10|DIAS_HABILES",
        "PLAZO DE UN MES|1|MESES",
        "plazo de treinta días naturales|30|DIAS_NATURALES",
        "PLAZO DE 30 DÍAS NATURALES|30|DIAS_NATURALES",
        "en el plazo de un año|1|ANIOS",
        "EN EL PLAZO DE UN AÑO|1|ANIOS"})
    void reconoceElPlazoEnMayusculasMinusculasYCifras(String text, int quantity, String unit) {
        assertThat(read(text).deadlines()).singleElement().satisfies(d -> {
            assertThat(d.quantity()).isEqualTo(quantity);
            assertThat(d.unit()).isEqualTo(unit);
            assertThat(d.page()).isEqualTo(1);
        });
    }

    @Test
    void sinPlazoNoInventaNinguno() {
        assertThat(read("Se tiene por personada a la parte. Han pasado veinte días desde la vista.").deadlines()).isEmpty();
    }

    @Test
    void reconoceObligacionesEnMayusculas() {
        assertThat(read("REQUIÉRASE A LA PARTE ACTORA PARA QUE SUBSANE LA DEMANDA.").obligations()).hasSize(1);
        assertThat(read("Visto. Requiérase a la parte actora\npara que subsane la demanda. Se condena a la demandada a pagar. Fin.").obligations())
                .containsExactly("Requiérase a la parte actora para que subsane la demanda. (pág. 1)", "Se condena a la demandada a pagar. (pág. 1)");
    }
}
