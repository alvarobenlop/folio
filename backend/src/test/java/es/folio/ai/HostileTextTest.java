package es.folio.ai;

import static org.assertj.core.api.Assertions.assertThat;

import es.folio.documents.DocumentService.PageText;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Un documento puede venir de la parte contraria: ningún texto debe dejar colgado al servidor por las expresiones regulares. */
class HostileTextTest {
    private static final int SIZE = 200_000;

    @ParameterizedTest
    @ValueSource(strings = {"a", "a ", "Aa ", "1", "6", "61 ", "calle ", "calle aaaa ", "plazo de los ", "procedimiento ", "juzgado ", "condeno", "demandante: ", "\n", " \n", "D. Ana de la ", "x@", "a.b-", "ES12 ", "28079 ", "don ", "se requiere ", "Sr. Aa ", "3/", "1.000."})
    void ningunTextoAtascaElAnalisis(String seed) throws Exception {
        String text = seed.repeat(SIZE / seed.length());
        assertThat(CompletableFuture.supplyAsync(() -> LegalReader.read(List.of(new PageText(1, text)))).get(10, TimeUnit.SECONDS)).isNotNull();
        for (var p : Anonymizer.PATTERNS.entrySet()) assertThat(CompletableFuture.supplyAsync(() -> p.getValue().matcher(text).results().count()).get(10, TimeUnit.SECONDS)).as(p.getKey()).isNotNegative();
    }
}
