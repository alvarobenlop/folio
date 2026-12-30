package es.folio.data;

import es.folio.common.ApiException;
import es.folio.documents.FileTypes;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

/** Lectura y escritura de CSV y XLSX. */
public final class Tables {
    private Tables() {}

    public static List<List<String>> read(String name, byte[] content, int maxRows) throws IOException {
        String mime = FileTypes.verify(name, content);
        List<List<String>> rows = switch (mime) {
            case FileTypes.XLSX -> xlsx(content, maxRows);
            case "text/csv", "text/plain" -> csv(FileTypes.decode(content), maxRows);
            default -> throw ApiException.field("file", "Use un archivo CSV o XLSX");
        };
        if (rows.size() > maxRows + 1) throw ApiException.field("file", "El archivo supera las " + maxRows + " filas");
        return rows;
    }

    static List<List<String>> csv(String text, int max) {
        String first = text.lines().findFirst().orElse("");
        char sep = count(first, ';') >= count(first, ',') ? (count(first, '\t') > count(first, ';') ? '\t' : ';') : ',';
        List<List<String>> rows = new ArrayList<>();
        List<String> row = new ArrayList<>();
        StringBuilder cell = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (quoted) {
                if (c == '"' && i + 1 < text.length() && text.charAt(i + 1) == '"') {
                    cell.append('"');
                    i++;
                } else if (c == '"') quoted = false;
                else cell.append(c);
            } else if (c == '"' && cell.isEmpty()) quoted = true;
            else if (c == sep) {
                row.add(cell.toString().trim());
                cell.setLength(0);
            } else if (c == '\n' || c == '\r') {
                if (c == '\r' && i + 1 < text.length() && text.charAt(i + 1) == '\n') i++;
                row.add(cell.toString().trim());
                cell.setLength(0);
                if (row.stream().anyMatch(s -> !s.isEmpty())) rows.add(row);
                row = new ArrayList<>();
                if (rows.size() > max + 1) return rows;
            } else cell.append(c);
        }
        row.add(cell.toString().trim());
        if (row.stream().anyMatch(s -> !s.isEmpty())) rows.add(row);
        return rows;
    }

    private static long count(String s, char c) {
        return s.chars().filter(x -> x == c).count();
    }

    private static List<List<String>> xlsx(byte[] content, int max) throws IOException {
        List<List<String>> rows = new ArrayList<>();
        DataFormatter f = new DataFormatter(java.util.Locale.of("es", "ES"));
        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(content))) {
            for (var r : wb.getSheetAt(0)) {
                List<String> row = new ArrayList<>();
                for (int i = 0; i < Math.max(r.getLastCellNum(), 0); i++) {
                    var c = r.getCell(i);
                    if (c == null) row.add("");
                    else if (c.getCellType() == CellType.NUMERIC && DateUtil.isCellDateFormatted(c)) row.add(c.getLocalDateTimeCellValue().toLocalDate().toString());
                    else if (c.getCellType() == CellType.FORMULA) row.add(c.getCachedFormulaResultType() == CellType.NUMERIC ? String.valueOf(c.getNumericCellValue()) : c.getStringCellValue());
                    else row.add(f.formatCellValue(c).trim());
                }
                if (row.stream().anyMatch(s -> !s.isEmpty())) rows.add(row);
                if (rows.size() > max + 1) break;
            }
        }
        return rows;
    }

    public static BigDecimal number(String s) {
        if (s == null || s.isBlank()) return null;
        String n = s.replaceAll("[^0-9,.-]", "");
        if (n.contains(",")) n = n.replace(".", "").replace(',', '.');
        try {
            return new BigDecimal(n);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    public static LocalDate date(String s) {
        if (s == null || s.isBlank()) return null;
        for (String p : List.of("yyyy-MM-dd", "d/M/yyyy", "d-M-yyyy", "d.M.yyyy", "d/M/yy")) {
            try {
                return LocalDate.parse(s.trim(), DateTimeFormatter.ofPattern(p));
            } catch (DateTimeParseException e) {
                // se prueba el siguiente formato
            }
        }
        return null;
    }

    /** CSV para Excel en español. Neutraliza celdas que una hoja de cálculo interpretaría como fórmula. */
    public static String write(List<String> headers, List<List<String>> rows) {
        StringBuilder b = new StringBuilder("\uFEFF").append(String.join(";", headers.stream().map(Tables::cell).toList())).append("\r\n");
        for (List<String> r : rows) b.append(String.join(";", r.stream().map(Tables::cell).toList())).append("\r\n");
        return b.toString();
    }

    private static String cell(String s) {
        String v = s == null ? "" : s;
        if (!v.isEmpty() && "=+-@\t\r".indexOf(v.charAt(0)) >= 0 && !v.matches("-?[\\d.,]+( ?[€%])?")) v = "'" + v;
        return v.contains(";") || v.contains("\"") || v.contains("\n") || v.contains("\r") ? "\"" + v.replace("\"", "\"\"") + "\"" : v;
    }
}
