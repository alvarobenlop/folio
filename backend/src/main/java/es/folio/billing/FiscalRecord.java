package es.folio.billing;

import es.folio.common.Crypto;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * Registro de facturación encadenado con el algoritmo de huella que publica la AEAT para VERI*FACTU
 * (SHA-256 sobre campos concatenados). Prepara la arquitectura; NO supone cumplimiento ni remisión a la AEAT.
 */
public record FiscalRecord(String issuerTaxId, String number, LocalDate issueDate, String type, BigDecimal vat, BigDecimal total, String previousHash, OffsetDateTime generatedAt) {
    public String payload() {
        return "IDEmisorFactura=" + issuerTaxId.trim() + "&NumSerieFactura=" + number.trim() + "&FechaExpedicionFactura=" + issueDate.format(DateTimeFormatter.ofPattern("dd-MM-yyyy")) + "&TipoFactura=" + type
                + "&CuotaTotal=" + amount(vat) + "&ImporteTotal=" + amount(total) + "&Huella=" + previousHash + "&FechaHoraHusoGenRegistro=" + generatedAt.truncatedTo(java.time.temporal.ChronoUnit.SECONDS).format(DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssxxx"));
    }

    public String hash() {
        return hash(payload());
    }

    public static String hash(String payload) {
        return Crypto.sha256(payload).toUpperCase(Locale.ROOT);
    }

    private static String amount(BigDecimal v) {
        return v.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }
}
