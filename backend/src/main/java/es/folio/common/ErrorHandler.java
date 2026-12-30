package es.folio.common;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.apache.tomcat.util.http.InvalidParameterException;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.jdbc.UncategorizedSQLException;
import org.springframework.mail.MailException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.context.request.async.AsyncRequestNotUsableException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

@Slf4j
@RestControllerAdvice
public class ErrorHandler {
    public static final String UNAVAILABLE = "El servicio no está disponible en este momento. Inténtelo en unos minutos";

    public record ErrorBody(int status, String code, String message, Map<String, String> fields) {}

    static ResponseEntity<ErrorBody> body(HttpStatus s, String code, String msg, Map<String, String> fields) {
        return ResponseEntity.status(s).body(new ErrorBody(s.value(), code, msg, fields));
    }

    @ExceptionHandler(ApiException.class)
    ResponseEntity<ErrorBody> api(ApiException e) {
        return body(e.getStatus(), e.getCode(), e.getMessage(), e.getFields());
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<ErrorBody> validation(MethodArgumentNotValidException e) {
        Map<String, String> fields = new java.util.TreeMap<>(); // orden fijo: la validación no garantiza ninguno
        e.getBindingResult().getFieldErrors().forEach(f -> fields.putIfAbsent(f.getField(), f.getDefaultMessage()));
        return body(HttpStatus.UNPROCESSABLE_CONTENT, "NO_VALIDO", "Revise los campos marcados", fields);
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class, HandlerMethodValidationException.class, MultipartException.class, InvalidParameterException.class})
    ResponseEntity<ErrorBody> unreadable(Exception e) {
        log.info("Solicitud mal formada: {}", e.getMessage());
        return body(HttpStatus.BAD_REQUEST, "SOLICITUD_INCORRECTA", "La solicitud contiene datos con un formato incorrecto", Map.of());
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    ResponseEntity<ErrorBody> size(MaxUploadSizeExceededException e) {
        return body(HttpStatus.CONTENT_TOO_LARGE, "ARCHIVO_GRANDE", "El archivo supera el tamaño máximo permitido", Map.of());
    }

    @ExceptionHandler(AccessDeniedException.class)
    ResponseEntity<ErrorBody> denied(AccessDeniedException e) {
        return body(HttpStatus.FORBIDDEN, "SIN_PERMISO", "Su perfil no tiene permiso para esta operación", Map.of());
    }

    @ExceptionHandler(OptimisticLockingFailureException.class)
    ResponseEntity<ErrorBody> stale(OptimisticLockingFailureException e) {
        return body(HttpStatus.CONFLICT, "VERSION_ANTIGUA", "Otra persona ha modificado este registro. Recargue y vuelva a intentarlo", Map.of());
    }

    /** Dos operaciones se han esperado una a la otra: no se ha guardado nada y repetir es seguro. */
    @ExceptionHandler(PessimisticLockingFailureException.class)
    ResponseEntity<ErrorBody> busy(PessimisticLockingFailureException e) {
        log.warn("Bloqueo cruzado: {}", String.valueOf(e.getMostSpecificCause().getMessage()).lines().findFirst().orElse(""));
        return body(HttpStatus.CONFLICT, "REINTENTAR", "Otra operación estaba usando los mismos datos. No se ha guardado nada: vuelva a intentarlo", Map.of());
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    ResponseEntity<ErrorBody> integrity(DataIntegrityViolationException e) {
        String m = String.valueOf(e.getMostSpecificCause().getMessage());
        log.warn("Restricción de integridad: {}", m.lines().findFirst().orElse(""));
        if (m.contains("ux_clients_tax")) return body(HttpStatus.CONFLICT, "CONFLICTO", "Ya existe un cliente con ese NIF", Map.of("taxId", "Ya existe un cliente con ese NIF"));
        if (m.contains("0x00")) return body(HttpStatus.UNPROCESSABLE_CONTENT, "NO_VALIDO", "El texto contiene caracteres no válidos", Map.of());
        if (m.contains("foreign key") || m.contains("foránea")) return body(HttpStatus.UNPROCESSABLE_CONTENT, "NO_VALIDO", "Alguno de los registros relacionados no existe en este despacho", Map.of());
        return body(HttpStatus.CONFLICT, "CONFLICTO", "La operación entra en conflicto con datos existentes", Map.of());
    }

    @ExceptionHandler(UncategorizedSQLException.class)
    ResponseEntity<ErrorBody> guard(UncategorizedSQLException e) {
        if (e.getSQLException() != null && "P0001".equals(e.getSQLException().getSQLState())) {
            return body(HttpStatus.CONFLICT, "INALTERABLE", e.getSQLException().getMessage().lines().findFirst().orElse("").replaceFirst("^ERROR: ", ""), Map.of());
        }
        return unexpected(e);
    }

    /** La base de datos no responde: se dice sin rodeos y sin volcar la traza en cada petición. */
    @ExceptionHandler({DataAccessResourceFailureException.class, CannotCreateTransactionException.class})
    ResponseEntity<ErrorBody> database(Exception e) {
        log.error("Base de datos no disponible: {}", NestedExceptionUtils.getMostSpecificCause(e).getMessage());
        return body(HttpStatus.SERVICE_UNAVAILABLE, "NO_DISPONIBLE", UNAVAILABLE, Map.of());
    }

    /** El servidor de correo no responde o rechaza el mensaje. Lo que dependía de él se ha deshecho y se puede repetir. */
    @ExceptionHandler(MailException.class)
    ResponseEntity<ErrorBody> mail(MailException e) {
        log.warn("Fallo del servidor de correo: {}", e.getClass().getSimpleName());
        return body(HttpStatus.SERVICE_UNAVAILABLE, "CORREO", "El servidor de correo no ha aceptado el mensaje y no se ha guardado nada. Inténtelo en unos minutos", Map.of());
    }

    /** Quien pedía la respuesta ha cerrado la conexión, por ejemplo al dejar una descarga a medias: no hay a quién contestar ni nada que corregir. */
    @ExceptionHandler(AsyncRequestNotUsableException.class)
    void gone(AsyncRequestNotUsableException e) {
        log.debug("Conexión cerrada por el cliente: {}", e.getMessage());
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<ErrorBody> unexpected(Exception e) {
        if (e instanceof ErrorResponse er) {
            HttpStatus s = HttpStatus.valueOf(er.getStatusCode().value());
            return body(s, s.name(), s == HttpStatus.NOT_FOUND ? "Recurso no encontrado" : "Solicitud no admitida", Map.of());
        }
        String ref = UUID.randomUUID().toString().substring(0, 8);
        log.error("Error no controlado [{}]", ref, e);
        return body(HttpStatus.INTERNAL_SERVER_ERROR, "ERROR_INTERNO", "Se ha producido un error inesperado (referencia " + ref + ")", Map.of());
    }
}
