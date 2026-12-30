package es.folio.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import es.folio.common.Db;
import es.folio.common.FolioProperties;
import es.folio.common.Json;
import jakarta.servlet.http.Cookie;
import java.sql.SQLException;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.CannotGetJdbcConnectionException;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class SessionFilterTest {
    /** Con la base caída se responde 503 con un mensaje, no la página de error del servidor ni una sesión vacía. */
    @Test
    void sinBaseDeDatosNoSeAtiendeLaPeticion() throws Exception {
        Db db = mock(Db.class);
        when(db.one(any(), anyString(), any(Object[].class))).thenThrow(new CannotGetJdbcConnectionException("prueba", new SQLException("conexión rechazada")));
        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/cases");
        req.setCookies(new Cookie(SessionFilter.COOKIE, "cualquiera"));
        MockHttpServletResponse res = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();
        new SessionFilter(db, new RateLimiter(), mock(FolioProperties.class)).doFilter(req, res, chain);
        assertThat(res.getStatus()).isEqualTo(503);
        assertThat(Json.read(res.getContentAsString()).path("code").asString()).isEqualTo("NO_DISPONIBLE");
        assertThat(chain.getRequest()).as("la petición no sigue adelante").isNull();
    }
}
