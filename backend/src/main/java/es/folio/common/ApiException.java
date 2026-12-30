package es.folio.common;

import java.util.Map;
import lombok.Getter;
import org.springframework.http.HttpStatus;

/** Error de negocio con mensaje apto para el usuario. */
@Getter
public class ApiException extends RuntimeException {
    private final HttpStatus status;
    private final String code;
    private final transient Map<String, String> fields;

    public ApiException(HttpStatus status, String code, String message, Map<String, String> fields) {
        super(message);
        this.status = status;
        this.code = code;
        this.fields = fields;
    }

    public static ApiException notFound(String what) {
        return new ApiException(HttpStatus.NOT_FOUND, "NO_ENCONTRADO", what + ": no existe o no tiene acceso", Map.of());
    }

    public static ApiException invalid(String message) {
        return new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "NO_VALIDO", message, Map.of());
    }

    public static ApiException field(String field, String message) {
        return new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "NO_VALIDO", message, Map.of(field, message));
    }

    /** Dato que ya existe, señalado en su campo. */
    public static ApiException duplicate(String field, String message) {
        return new ApiException(HttpStatus.CONFLICT, "CONFLICTO", message, Map.of(field, message));
    }

    public static ApiException conflict(String message) {
        return new ApiException(HttpStatus.CONFLICT, "CONFLICTO", message, Map.of());
    }

    public static ApiException forbidden(String message) {
        return new ApiException(HttpStatus.FORBIDDEN, "SIN_PERMISO", message, Map.of());
    }

    public static ApiException tooMany(String message) {
        return new ApiException(HttpStatus.TOO_MANY_REQUESTS, "DEMASIADAS_SOLICITUDES", message, Map.of());
    }
}
