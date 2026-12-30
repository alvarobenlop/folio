package es.folio.documents;

import es.folio.common.ApiException;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipInputStream;

/** Tipo real del archivo por su contenido: la extensión y la cabecera del navegador no son de fiar. */
public final class FileTypes {
    public static final String PDF = "application/pdf";
    public static final String DOCX = "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
    public static final String XLSX = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
    private static final Map<String, String> BY_EXTENSION = Map.of("pdf", PDF, "docx", DOCX, "xlsx", XLSX, "csv", "text/csv", "txt", "text/plain", "jpg", "image/jpeg", "jpeg", "image/jpeg", "png", "image/png");

    private FileTypes() {}

    /** Devuelve el MIME verificado o rechaza el archivo. */
    public static String verify(String fileName, byte[] b) {
        if (b.length == 0) throw ApiException.field("file", "El archivo está vacío");
        String expected = BY_EXTENSION.get(extension(fileName));
        if (expected == null) throw ApiException.field("file", "Formato no admitido. Use PDF, DOCX, XLSX, CSV, JPG, PNG o TXT");
        boolean ok = switch (expected) {
            case PDF -> new String(b, 0, Math.min(b.length, 1024), StandardCharsets.ISO_8859_1).contains("%PDF-");
            case DOCX -> office(b, "word/document.xml");
            case XLSX -> office(b, "xl/workbook.xml");
            case "image/jpeg" -> b.length > 3 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF;
            case "image/png" -> b.length > 8 && (b[0] & 0xFF) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G';
            default -> text(b);
        };
        if (!ok) throw ApiException.field("file", "El contenido del archivo no corresponde a su extensión");
        return expected;
    }

    private static boolean office(byte[] b, String required) {
        if (b.length < 4 || b[0] != 'P' || b[1] != 'K') return false;
        Set<String> names = new HashSet<>();
        try (ZipInputStream z = new ZipInputStream(new ByteArrayInputStream(b))) {
            for (var e = z.getNextEntry(); e != null; e = z.getNextEntry()) {
                names.add(e.getName());
                if (names.size() > 5000) return false;
            }
        } catch (IOException e) {
            return false;
        }
        if (names.stream().anyMatch(n -> n.toLowerCase(Locale.ROOT).endsWith("vbaproject.bin"))) throw ApiException.field("file", "No se admiten documentos con macros");
        return names.contains("[Content_Types].xml") && names.contains(required);
    }

    private static boolean text(byte[] b) {
        for (int i = 0; i < b.length; i++) {
            int c = b[i] & 0xFF;
            if (c < 32 && c != '\t' && c != '\n' && c != '\r' && c != '\f') return false;
        }
        return true;
    }

    /** UTF-8 si es válido; si no, Windows-1252, habitual en exportaciones de Excel. */
    public static String decode(byte[] b) {
        try {
            String s = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(b)).toString();
            return s.startsWith("\uFEFF") ? s.substring(1) : s;
        } catch (CharacterCodingException e) {
            return new String(b, java.nio.charset.Charset.forName("windows-1252"));
        }
    }

    public static String extension(String name) {
        int dot = name == null ? -1 : name.lastIndexOf('.');
        return dot < 0 ? "" : name.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    /** Nombre seguro: sin rutas, caracteres de control ni reservados. */
    public static String safeName(String name) {
        String n = Normalizer.normalize(name == null ? "" : name, Normalizer.Form.NFC);
        n = n.substring(Math.max(n.lastIndexOf('/'), n.lastIndexOf('\\')) + 1).replaceAll("[\\p{Cntrl}\\p{Cf}<>:\"|?*]", "").replaceAll("^\\.+", "").strip();
        if (n.isBlank()) n = "documento";
        String ext = extension(n);
        if (n.length() > 150) n = n.substring(0, 145 - ext.length()) + "." + ext;
        return n;
    }
}
