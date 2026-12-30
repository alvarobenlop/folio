package es.folio.common;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;

public final class Dates {
    public static final DateTimeFormatter ES = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private Dates() {}

    public static String es(LocalDate d) {
        return d == null ? "" : d.format(ES);
    }
}
