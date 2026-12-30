package es.folio.common;

import java.util.Locale;

/** Validación de NIF, NIE y CIF con dígito de control. */
public final class TaxId {
    private static final String LETTERS = "TRWAGMYFPDXBNJZSQVHLCKE";
    private static final String CIF_LETTERS = "JABCDEFGHI";

    private TaxId() {}

    public static String normalize(String s) {
        if (s == null || s.isBlank()) return null;
        return s.toUpperCase(Locale.ROOT).replaceAll("[\\s.\\-]", "");
    }

    public static boolean valid(String raw) {
        String s = normalize(raw);
        if (s == null) return false;
        if (s.matches("\\d{8}[A-Z]")) return LETTERS.charAt(Integer.parseInt(s.substring(0, 8)) % 23) == s.charAt(8);
        if (s.matches("[XYZ]\\d{7}[A-Z]")) return LETTERS.charAt(Integer.parseInt("XYZ".indexOf(s.charAt(0)) + s.substring(1, 8)) % 23) == s.charAt(8);
        if (s.matches("[KLM]\\d{7}[A-Z]")) return LETTERS.charAt(Integer.parseInt(s.substring(1, 8)) % 23) == s.charAt(8);
        if (!s.matches("[ABCDEFGHJNPQRSUVW]\\d{7}[0-9A-J]")) return false;
        int sum = 0;
        for (int i = 1; i <= 7; i++) {
            int d = s.charAt(i) - '0';
            if (i % 2 == 1) {
                d *= 2;
                d = d / 10 + d % 10;
            }
            sum += d;
        }
        int control = (10 - sum % 10) % 10;
        char c = s.charAt(8);
        boolean letter = "PQRSNW".indexOf(s.charAt(0)) >= 0;
        boolean digit = "ABEH".indexOf(s.charAt(0)) >= 0;
        return (!letter && c == '0' + control) || (!digit && c == CIF_LETTERS.charAt(control));
    }

    /** Normaliza y rechaza un identificador español mal formado. Los extranjeros se aceptan si el país no es España. */
    public static String check(String raw, String country, String field) {
        String s = normalize(raw);
        if (s == null) return null;
        boolean spain = country == null || country.isBlank() || country.equalsIgnoreCase("España");
        if (spain && !valid(s)) throw ApiException.field(field, "El NIF/NIE/CIF no es correcto: revise la letra o dígito de control");
        return s;
    }
}
