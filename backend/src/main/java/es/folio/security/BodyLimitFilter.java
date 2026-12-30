package es.folio.security;

import es.folio.common.Json;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Tope de tamaño antes de saber quién llama. Sin él, cualquiera podría agotar la memoria con un JSON enorme en /mcp, un aviso o el acceso.
 * Solo las subidas de archivos de la interfaz pueden ser mayores, y esas llevan el testigo CSRF en la cabecera: así Spring
 * rechaza a quien no tiene sesión sin llegar a leer el archivo.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
class BodyLimitFilter extends OncePerRequestFilter {
    static final int MAX = 2 * 1024 * 1024;

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain) throws ServletException, IOException {
        String type = req.getContentType();
        boolean upload = type != null && type.toLowerCase(java.util.Locale.ROOT).startsWith("multipart/") && req.getRequestURI().startsWith("/api/") && req.getHeader("X-XSRF-TOKEN") != null;
        if (upload) {
            chain.doFilter(req, res);
        } else if (req.getContentLengthLong() > MAX) {
            res.setStatus(413);
            res.setContentType(MediaType.APPLICATION_JSON_VALUE);
            res.setCharacterEncoding("UTF-8");
            res.setHeader("Connection", "close");
            res.getWriter().write(Json.write(Map.of("status", 413, "code", "SOLICITUD_GRANDE", "message", "La solicitud supera el tamaño máximo permitido", "fields", Map.of())));
        } else {
            chain.doFilter(req.getContentLengthLong() >= 0 ? req : new Limited(req), res);
        }
    }

    /** Envío por trozos, sin longitud declarada: se cuenta al leer. */
    private static class Limited extends HttpServletRequestWrapper {
        private ServletInputStream in;

        Limited(HttpServletRequest r) {
            super(r);
        }

        @Override
        public ServletInputStream getInputStream() throws IOException {
            if (in == null) in = new Counting(super.getInputStream());
            return in;
        }

        @Override
        public BufferedReader getReader() throws IOException {
            return new BufferedReader(new InputStreamReader(getInputStream(), getCharacterEncoding() == null ? StandardCharsets.UTF_8 : java.nio.charset.Charset.forName(getCharacterEncoding())));
        }
    }

    private static class Counting extends ServletInputStream {
        private final ServletInputStream in;
        private long read;

        Counting(ServletInputStream in) {
            this.in = in;
        }

        private int count(int n) throws IOException {
            if (n > 0 && (read += n) > MAX) throw new IOException("La solicitud supera el tamaño máximo permitido");
            return n;
        }

        @Override
        public int read() throws IOException {
            int b = in.read();
            if (b >= 0) count(1);
            return b;
        }

        @Override
        public int read(byte[] b, int off, int len) throws IOException {
            return count(in.read(b, off, len));
        }

        @Override
        public boolean isFinished() {
            return in.isFinished();
        }

        @Override
        public boolean isReady() {
            return in.isReady();
        }

        @Override
        public void setReadListener(ReadListener l) {
            in.setReadListener(l);
        }
    }
}
