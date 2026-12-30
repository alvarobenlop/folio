package es.folio.billing;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/** Cálculo de importes. IVA por tipo sobre la base agregada; los suplidos no llevan IVA ni IRPF. */
public final class Money {
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private Money() {}

    public record Line(String kind, String description, BigDecimal quantity, BigDecimal unitPrice, BigDecimal discountPct, BigDecimal vatRate, BigDecimal base, BigDecimal vat) {
        public boolean disbursement() {
            return "SUPLIDO".equals(kind);
        }
    }
    public record VatGroup(BigDecimal rate, BigDecimal base, BigDecimal vat) {}
    public record Totals(List<Line> lines, List<VatGroup> vatGroups, BigDecimal subtotal, BigDecimal vat, BigDecimal irpf, BigDecimal disbursements, BigDecimal total) {}

    public static Line line(String kind, String description, BigDecimal quantity, BigDecimal unitPrice, BigDecimal discountPct, BigDecimal vatRate) {
        BigDecimal d = discountPct == null ? BigDecimal.ZERO : discountPct;
        BigDecimal rate = "SUPLIDO".equals(kind) || vatRate == null ? BigDecimal.ZERO : vatRate;
        BigDecimal base = round(quantity.multiply(unitPrice).multiply(HUNDRED.subtract(d)).divide(HUNDRED, 8, RoundingMode.HALF_UP));
        return new Line(kind, description, quantity, unitPrice, d, rate, base, pct(base, rate));
    }

    public static Totals totals(List<Line> lines, BigDecimal irpfRate) {
        Map<BigDecimal, BigDecimal> byRate = new TreeMap<>();
        BigDecimal disbursements = BigDecimal.ZERO;
        for (Line l : lines) {
            if (l.disbursement()) disbursements = disbursements.add(l.base);
            else byRate.merge(l.vatRate, l.base, BigDecimal::add);
        }
        List<VatGroup> groups = new ArrayList<>();
        BigDecimal subtotal = BigDecimal.ZERO;
        BigDecimal vat = BigDecimal.ZERO;
        for (var e : byRate.entrySet()) {
            BigDecimal v = pct(e.getValue(), e.getKey());
            groups.add(new VatGroup(e.getKey(), e.getValue(), v));
            subtotal = subtotal.add(e.getValue());
            vat = vat.add(v);
        }
        BigDecimal irpf = pct(subtotal, irpfRate == null ? BigDecimal.ZERO : irpfRate);
        return new Totals(lines, groups, round(subtotal), round(vat), irpf, round(disbursements), round(subtotal.add(vat).subtract(irpf).add(disbursements)));
    }

    public static BigDecimal pct(BigDecimal amount, BigDecimal rate) {
        return round(amount.multiply(rate).divide(HUNDRED, 8, RoundingMode.HALF_UP));
    }

    public static BigDecimal round(BigDecimal v) {
        return v.setScale(2, RoundingMode.HALF_UP);
    }

    public static String eur(BigDecimal v) {
        return number(v) + " €";
    }

    public static String number(BigDecimal v) {
        NumberFormat f = NumberFormat.getNumberInstance(Locale.of("es", "ES"));
        f.setMinimumFractionDigits(2);
        f.setMaximumFractionDigits(2);
        if (f instanceof java.text.DecimalFormat d) {
            var s = d.getDecimalFormatSymbols();
            s.setGroupingSeparator('.');
            d.setDecimalFormatSymbols(s);
            d.setGroupingSize(3);
        }
        return f.format(v == null ? BigDecimal.ZERO : v);
    }

    public static String plain(BigDecimal v) {
        return v == null ? "" : v.stripTrailingZeros().toPlainString().replace('.', ',');
    }
}
