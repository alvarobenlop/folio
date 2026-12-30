package es.folio.documents;

import es.folio.common.FolioProperties;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import javax.imageio.ImageIO;
import lombok.RequiredArgsConstructor;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.apache.poi.xwpf.usermodel.IBodyElement;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.springframework.stereotype.Component;

/** Texto por páginas. OCR (Tesseract, español) solo cuando el PDF no lleva texto o es una imagen. */
@Component
@RequiredArgsConstructor
public class TextExtractor {
    private static final int MAX_PAGES = 400;
    private static final int MAX_OCR_PAGES = 60;
    private static final Extraction NO_OCR = new Extraction(List.of(), "OCR", null, "El OCR no está instalado en este servidor");
    private final FolioProperties props;
    private Boolean available;

    public record Extraction(List<String> pages, String method, Double confidence, String warning) {
        public boolean empty() {
            return pages.stream().allMatch(String::isBlank);
        }
    }

    /** Se comprueba una vez, al necesitarlo por primera vez. */
    public synchronized boolean ocrAvailable() {
        if (available == null) {
            List<String> cmd = new ArrayList<>(props.ocr().command());
            cmd.add("--version");
            try {
                Process p = new ProcessBuilder(cmd).redirectOutput(ProcessBuilder.Redirect.DISCARD).redirectError(ProcessBuilder.Redirect.DISCARD).start();
                available = p.waitFor(20, TimeUnit.SECONDS) && p.exitValue() == 0;
            } catch (IOException e) {
                available = false;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
        }
        return available;
    }

    public Extraction extract(String mime, byte[] content) throws IOException {
        return switch (mime) {
            case FileTypes.PDF -> pdf(content);
            case FileTypes.DOCX -> new Extraction(List.of(docx(content)), "TEXTO", null, null);
            case FileTypes.XLSX -> new Extraction(xlsx(content), "TEXTO", null, null);
            case "image/jpeg", "image/png" -> ocr(List.of(ImageIO.read(new ByteArrayInputStream(content))));
            default -> new Extraction(List.of(FileTypes.decode(content)), "TEXTO", null, null);
        };
    }

    private Extraction pdf(byte[] content) throws IOException {
        try (PDDocument doc = Loader.loadPDF(content)) {
            int n = Math.min(doc.getNumberOfPages(), MAX_PAGES);
            List<String> pages = new ArrayList<>();
            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setSortByPosition(true);
            for (int i = 1; i <= n; i++) {
                stripper.setStartPage(i);
                stripper.setEndPage(i);
                pages.add(stripper.getText(doc).strip());
            }
            long chars = pages.stream().mapToLong(String::length).sum();
            if (chars >= 25L * n) return new Extraction(pages, "TEXTO", null, doc.getNumberOfPages() > MAX_PAGES ? "Solo se han leído las primeras " + MAX_PAGES + " páginas" : null);
            PDFRenderer renderer = new PDFRenderer(doc);
            List<BufferedImage> images = new ArrayList<>();
            for (int i = 0; i < Math.min(n, MAX_OCR_PAGES); i++) images.add(renderer.renderImageWithDPI(i, 200));
            Extraction e = ocr(images);
            // Un PDF breve con texto propio no se pierde porque el OCR no esté disponible.
            if (e.empty() && chars > 0) return new Extraction(pages, "TEXTO", null, null);
            return new Extraction(e.pages, e.method, e.confidence, n > MAX_OCR_PAGES ? "OCR limitado a las primeras " + MAX_OCR_PAGES + " páginas" : e.warning);
        }
    }

    /** Un proceso externo por página: una imagen maliciosa no compromete la aplicación. */
    private Extraction ocr(List<BufferedImage> images) throws IOException {
        if (!ocrAvailable()) return NO_OCR;
        List<String> pages = new ArrayList<>();
        double sum = 0;
        int words = 0;
        for (BufferedImage img : images) {
            if (img == null) continue;
            StringBuilder b = new StringBuilder();
            String line = null;
            for (String row : tsv(img).split("\\R")) {
                String[] c = row.split("\t", -1);
                if (c.length < 12 || !c[0].equals("5") || c[11].isBlank()) continue;
                String key = c[2] + "." + c[3] + "." + c[4];
                if (line != null) b.append(key.equals(line) ? ' ' : '\n');
                line = key;
                b.append(c[11].strip());
                sum += Double.parseDouble(c[10]);
                words++;
            }
            pages.add(b.toString());
        }
        return new Extraction(pages, "OCR", words == 0 ? null : sum / words, null);
    }

    private String tsv(BufferedImage img) throws IOException {
        Path in = Files.createTempFile("folio-ocr", ".png");
        Path out = Files.createTempFile("folio-ocr", ".tsv");
        try {
            ImageIO.write(img, "png", in.toFile());
            List<String> cmd = new ArrayList<>(props.ocr().command());
            cmd.addAll(List.of(in.toString(), "stdout", "-l", props.ocr().language(), "--dpi", "200", "tsv"));
            Process p = new ProcessBuilder(cmd).redirectOutput(out.toFile()).redirectError(ProcessBuilder.Redirect.DISCARD).start();
            if (!p.waitFor(120, TimeUnit.SECONDS)) {
                p.destroyForcibly();
                throw new IOException("El OCR ha superado los dos minutos");
            }
            if (p.exitValue() != 0) throw new IOException("El OCR terminó con error " + p.exitValue());
            return Files.readString(out);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException(e);
        } finally {
            Files.deleteIfExists(in);
            Files.deleteIfExists(out);
        }
    }

    private static String docx(byte[] content) throws IOException {
        StringBuilder b = new StringBuilder();
        try (XWPFDocument d = new XWPFDocument(new ByteArrayInputStream(content))) {
            for (IBodyElement e : d.getBodyElements()) {
                if (e instanceof XWPFParagraph p) b.append(p.getText()).append('\n');
                else if (e instanceof XWPFTable t) b.append(t.getText()).append('\n');
            }
        }
        return b.toString().strip();
    }

    private static List<String> xlsx(byte[] content) throws IOException {
        List<String> sheets = new ArrayList<>();
        DataFormatter f = new DataFormatter(java.util.Locale.of("es", "ES"));
        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(content))) {
            for (var sheet : wb) {
                StringBuilder b = new StringBuilder(sheet.getSheetName()).append('\n');
                for (var row : sheet) {
                    List<String> cells = new ArrayList<>();
                    row.forEach(c -> cells.add(f.formatCellValue(c)));
                    b.append(String.join(" | ", cells)).append('\n');
                    if (b.length() > 500_000) break;
                }
                sheets.add(b.toString().strip());
            }
        }
        return sheets;
    }
}
