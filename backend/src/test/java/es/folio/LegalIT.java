package es.folio;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/** Reglas y calendarios tal como los guarda la base de datos, con vencimientos contados a mano. */
class LegalIT extends IntegrationTest {
    private JsonNode rule(Actor a, String code) {
        for (JsonNode r : get(a, "/api/deadline-rules").expect(200).json()) if (r.path("code").asString().equals(code)) return r;
        throw new AssertionError("Falta la regla " + code);
    }

    private String due(Actor a, String code, String day, String region, String local) {
        String calendar = null;
        for (JsonNode c : get(a, "/api/calendars").expect(200).json()) if (c.path("name").asString().equals(local)) calendar = c.path("id").asString();
        assertThat(local == null).isEqualTo(calendar == null);
        return post(a, "/api/deadlines/calculate", obj("ruleId", rule(a, code).path("id").asString(), "notifiedOn", day, "mode", "DIRECTA", "regionCode", region, "localCalendarId", calendar)).expect(200).str("dueOn");
    }

    @Test
    void cadaReglaTieneSuTextoLiteralYSuVigencia() {
        Actor a = actor(newOrg(), "ABOGADO");
        // Expresión que debe figurar en el precepto principal, según la duración de la regla.
        Map<String, String> words = Map.ofEntries(Map.entry("LEC_CONTESTACION_ORDINARIO", "plazo de veinte días"), Map.entry("LEC_CONTESTACION_VERBAL", "plazo de diez días"), Map.entry("LEC_REPOSICION", "plazo de cinco días"),
                Map.entry("LEC_APELACION", "plazo de veinte días"), Map.entry("LEC_MONITORIO_OPOSICION", "plazo de veinte días"), Map.entry("LEC_MONITORIO_IMPUGNACION", "plazo de diez días"), Map.entry("LEC_MONITORIO_DEMANDA", "plazo de un mes"),
                Map.entry("LRJS_DESPIDO", "caducará a los veinte días"), Map.entry("LRJS_SUPLICACION_ANUNCIO", "cinco días siguientes"), Map.entry("LJCA_CONTENCIOSO", "dos meses"), Map.entry("LJCA_REPOSICION", "cinco días"),
                Map.entry("LJCA_APELACION", "quince días"), Map.entry("LJCA_CASACION", "treinta días"), Map.entry("LPAC_ALZADA", "un mes"), Map.entry("LPAC_REPOSICION", "un mes"), Map.entry("LECRIM_REFORMA", "tres días"), Map.entry("LECRIM_APELACION", "cinco días"));
        for (JsonNode r : get(a, "/api/deadline-rules").expect(200).json()) {
            String code = r.path("code").asString();
            JsonNode l = get(a, "/api/deadline-rules/" + r.path("id").asString() + "/provisions").expect(200).json();
            assertThat(l.size()).as(code).isPositive();
            assertThat(r.path("validFrom").asString()).as(code).isNotBlank();
            for (JsonNode p : l) assertThat(p.path("url").asString()).startsWith("https://www.boe.es/");
            if (words.containsKey(code)) assertThat(l.get(0).path("body").asString()).as(code).contains(words.get(code));
        }
        assertThat(rule(a, "LRJS_DESPIDO").path("validFrom").asString()).isEqualTo("2026-11-19");
    }

    @Test
    void losFestivosDeCadaTerritorioCambianElVencimiento() {
        Actor a = actor(newOrg(), "ABOGADO");
        // Miércoles 9 de septiembre. Madrid: 10, 11, 14, 15 y 16. Cataluña no cuenta el 11.
        assertThat(due(a, "LEC_REPOSICION", "2026-09-09", "MD", null)).isEqualTo("2026-09-16");
        assertThat(due(a, "LEC_REPOSICION", "2026-09-09", "CT", null)).isEqualTo("2026-09-17");
        // Despido, lunes 3 de agosto (agosto cuenta): veinte días hasta el 31. En La Palma el día 5 es fiesta insular.
        assertThat(due(a, "LRJS_DESPIDO", "2026-08-03", "CN", null)).isEqualTo("2026-08-31");
        assertThat(due(a, "LRJS_DESPIDO", "2026-08-03", "CN", "Isla: La Palma")).isEqualTo("2026-09-01");
        assertThat(due(a, "LRJS_DESPIDO", "2026-08-03", "CN", "Isla: Tenerife")).isEqualTo("2026-08-31");
        // El mismo despido fuera de agosto coincide con contar días hábiles normales.
        assertThat(due(a, "LEC_CONTESTACION_ORDINARIO", "2026-08-03", "CN", null)).isEqualTo("2026-09-28");
        post(a, "/api/deadlines/calculate", obj("ruleId", rule(a, "LEC_REPOSICION").path("id").asString(), "notifiedOn", "2026-09-09", "regionCode", "ZZ")).expect(422);
    }
}
