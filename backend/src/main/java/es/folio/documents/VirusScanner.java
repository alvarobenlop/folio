package es.folio.documents;

import es.folio.common.ApiException;
import es.folio.common.FolioProperties;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * Análisis con ClamAV (protocolo INSTREAM). Sin ClamAV configurado el archivo se marca NO_ANALIZADO:
 * nunca se presenta como limpio algo que no se ha revisado. Si está configurado y falla, se rechaza la subida.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class VirusScanner {
    private static final String EICAR = "X5O!P%@AP[4\\PZX54(P^)7CC)7}$" + "EICAR-STANDARD-ANTIVIRUS-TEST-FILE!$H+H*";
    private final FolioProperties props;

    public boolean configured() {
        return props.clamav().host() != null && !props.clamav().host().isBlank();
    }

    public String scan(byte[] content) {
        if (content.length < 1024 && new String(content, StandardCharsets.ISO_8859_1).contains(EICAR)) throw infected();
        if (!configured()) return "NO_ANALIZADO";
        try (Socket s = new Socket()) {
            s.connect(new InetSocketAddress(props.clamav().host(), props.clamav().port()), 3000);
            s.setSoTimeout(30000);
            DataOutputStream out = new DataOutputStream(s.getOutputStream());
            out.write("zINSTREAM\0".getBytes(StandardCharsets.US_ASCII));
            for (int off = 0; off < content.length; off += 65536) {
                int n = Math.min(65536, content.length - off);
                out.writeInt(n);
                out.write(content, off, n);
            }
            out.writeInt(0);
            out.flush();
            String reply = new String(s.getInputStream().readNBytes(1024), StandardCharsets.US_ASCII);
            if (reply.contains("FOUND")) throw infected();
            if (reply.contains("OK")) return "LIMPIO";
            throw new IOException("Respuesta inesperada: " + reply.trim());
        } catch (IOException e) {
            log.error("Antivirus no disponible", e);
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "ANTIVIRUS", "El antivirus no responde y el archivo no se ha guardado. Inténtelo en unos minutos", java.util.Map.of());
        }
    }

    private static ApiException infected() {
        return ApiException.field("file", "El antivirus ha detectado una amenaza. El archivo no se ha guardado");
    }
}
