package es.folio.documents;

import com.openhtmltopdf.pdfboxout.PdfRendererBuilder;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
import org.apache.poi.xwpf.usermodel.ParagraphAlignment;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFRun;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.springframework.http.ContentDisposition;
import org.springframework.http.ResponseEntity;

/** Un único modelo de documento que se imprime como PDF o DOCX. */
public final class Exporter {
    private Exporter() {}

    /** numeric: índices de columnas alineadas a la derecha. */
    public record Table(List<String> headers, List<List<String>> rows, List<Integer> numeric) {}
    public record Doc(String title, List<String> letterhead, List<String> recipient, List<List<String>> facts, List<String> paragraphs, List<Table> tables, List<List<String>> totals, List<String> notes) {}

    public static ResponseEntity<byte[]> response(Doc doc, String format, String name) {
        boolean docx = "docx".equalsIgnoreCase(format);
        String file = FileTypes.safeName(name.replace('/', '-')) + (docx ? ".docx" : ".pdf");
        return ResponseEntity.ok().header("Content-Type", docx ? FileTypes.DOCX : FileTypes.PDF)
                .header("Content-Disposition", ContentDisposition.attachment().filename(file, java.nio.charset.StandardCharsets.UTF_8).build().toString()).body(docx ? docx(doc) : pdf(doc));
    }

    public static byte[] pdf(Doc d) {
        StringBuilder h = new StringBuilder("<html><head><style>")
                .append("@page{size:A4;margin:20mm 18mm 20mm 18mm;@bottom-right{content:'Página ' counter(page) ' de ' counter(pages);font:8pt 'Plex';color:#5b6675}}")
                .append("body{font-family:'Plex';font-size:9.5pt;line-height:1.45;color:#1a2433}h1{font-size:17pt;margin:0 0 4mm;font-weight:bold;color:#14263f}")
                .append("table{width:100%;border-collapse:collapse;-fs-table-paginate:paginate}td,th{vertical-align:top;text-align:left}.head td{padding-bottom:9mm}.head .r{text-align:right}")
                .append(".facts td{padding:.6mm 4mm .6mm 0}.facts td:first-child{color:#5b6675;width:38mm}.lines{margin:6mm 0 3mm}.lines th{border-bottom:1pt solid #14263f;padding:1.5mm 2mm;font-weight:bold}.lines td{border-bottom:.4pt solid #d5dbe3;padding:1.6mm 2mm}")
                .append(".n{text-align:right;white-space:nowrap}.totals{width:78mm;margin-left:auto}.totals td{padding:1mm 2mm}.totals tr:last-child td{border-top:1pt solid #14263f;font-weight:bold;font-size:11pt}p{margin:0 0 2.6mm;white-space:pre-wrap}.notes{margin-top:7mm;font-size:8.5pt;color:#465264}")
                .append("</style></head><body><table class='head'><tr><td>").append(lines(d.letterhead)).append("</td><td class='r'>").append(lines(d.recipient)).append("</td></tr></table><h1>").append(x(d.title)).append("</h1>");
        if (!d.facts.isEmpty()) {
            h.append("<table class='facts'>");
            d.facts.forEach(f -> h.append("<tr><td>").append(x(f.get(0))).append("</td><td>").append(x(f.get(1))).append("</td></tr>"));
            h.append("</table>");
        }
        d.paragraphs.forEach(p -> h.append("<p>").append(p.isBlank() ? "&#160;" : x(p)).append("</p>"));
        for (Table t : d.tables) {
            h.append("<table class='lines'><thead><tr>");
            for (int i = 0; i < t.headers.size(); i++) h.append(t.numeric.contains(i) ? "<th class='n'>" : "<th>").append(x(t.headers.get(i))).append("</th>");
            h.append("</tr></thead><tbody>");
            for (List<String> r : t.rows) {
                h.append("<tr>");
                for (int i = 0; i < r.size(); i++) h.append(t.numeric.contains(i) ? "<td class='n'>" : "<td>").append(x(r.get(i))).append("</td>");
                h.append("</tr>");
            }
            h.append("</tbody></table>");
        }
        if (!d.totals.isEmpty()) {
            h.append("<table class='totals'>");
            d.totals.forEach(t -> h.append("<tr><td>").append(x(t.get(0))).append("</td><td class='n'>").append(x(t.get(1))).append("</td></tr>"));
            h.append("</table>");
        }
        if (!d.notes.isEmpty()) {
            h.append("<div class='notes'>");
            d.notes.forEach(n -> h.append("<p>").append(x(n)).append("</p>"));
            h.append("</div>");
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try {
            PdfRendererBuilder b = new PdfRendererBuilder();
            b.useFastMode();
            b.useFont(() -> Exporter.class.getResourceAsStream("/fonts/IBMPlexSans-Regular.ttf"), "Plex", 400, com.openhtmltopdf.outputdevice.helper.BaseRendererBuilder.FontStyle.NORMAL, true);
            b.useFont(() -> Exporter.class.getResourceAsStream("/fonts/IBMPlexSans-SemiBold.ttf"), "Plex", 700, com.openhtmltopdf.outputdevice.helper.BaseRendererBuilder.FontStyle.NORMAL, true);
            b.withHtmlContent(h.append("</body></html>").toString(), null);
            b.withProducer("Folio");
            b.toStream(out);
            b.run();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return out.toByteArray();
    }

    private static String lines(List<String> l) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < l.size(); i++) if (l.get(i) != null && !l.get(i).isBlank()) b.append(i == 0 ? "<b>" : "").append(x(l.get(i))).append(i == 0 ? "</b>" : "").append("<br/>");
        return b.toString();
    }

    private static String x(String s) {
        return s == null ? "" : s.replaceAll("[\\x00-\\x08\\x0B\\x0C\\x0E-\\x1F]", "").replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }

    public static byte[] docx(Doc d) {
        try (XWPFDocument w = new XWPFDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            d.letterhead.stream().filter(s -> s != null && !s.isBlank()).forEach(s -> para(w, s, false, 9, ParagraphAlignment.LEFT));
            d.recipient.stream().filter(s -> s != null && !s.isBlank()).forEach(s -> para(w, s, false, 9, ParagraphAlignment.RIGHT));
            para(w, d.title, true, 16, ParagraphAlignment.LEFT);
            d.facts.forEach(f -> para(w, f.get(0) + ": " + f.get(1), false, 10, ParagraphAlignment.LEFT));
            d.paragraphs.forEach(p -> para(w, p, false, 11, ParagraphAlignment.LEFT));
            for (Table t : d.tables) {
                XWPFTable table = w.createTable(t.rows.size() + 1, t.headers.size());
                table.setWidth("100%");
                for (int i = 0; i < t.headers.size(); i++) cell(table, 0, i, t.headers.get(i), true, t.numeric.contains(i));
                for (int r = 0; r < t.rows.size(); r++) for (int i = 0; i < t.headers.size(); i++) cell(table, r + 1, i, t.rows.get(r).get(i), false, t.numeric.contains(i));
                para(w, "", false, 6, ParagraphAlignment.LEFT);
            }
            for (int i = 0; i < d.totals.size(); i++) para(w, d.totals.get(i).get(0) + ": " + d.totals.get(i).get(1), i == d.totals.size() - 1, 11, ParagraphAlignment.RIGHT);
            d.notes.forEach(n -> para(w, n, false, 9, ParagraphAlignment.LEFT));
            w.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void para(XWPFDocument w, String text, boolean bold, int size, ParagraphAlignment align) {
        XWPFParagraph p = w.createParagraph();
        p.setAlignment(align);
        p.setSpacingAfter(100);
        write(p.createRun(), text, bold, size);
    }

    private static void cell(XWPFTable t, int r, int c, String text, boolean bold, boolean right) {
        XWPFParagraph p = t.getRow(r).getCell(c).getParagraphs().getFirst();
        if (right) p.setAlignment(ParagraphAlignment.RIGHT);
        write(p.createRun(), text, bold, 9);
    }

    private static void write(XWPFRun run, String text, boolean bold, int size) {
        String[] l = (text == null ? "" : text).split("\\R", -1);
        for (int i = 0; i < l.length; i++) {
            if (i > 0) run.addBreak();
            run.setText(l[i]);
        }
        run.setBold(bold);
        run.setFontSize(size);
        run.setFontFamily("Calibri");
    }
}
