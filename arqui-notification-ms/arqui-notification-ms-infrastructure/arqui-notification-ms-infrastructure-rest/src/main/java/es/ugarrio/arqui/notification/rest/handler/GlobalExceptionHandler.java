package es.ugarrio.arqui.notification.rest.handler;

import es.ugarrio.arqui.notification.domain.exception.DomainException;
import es.ugarrio.arqui.notification.domain.exception.NotificationNotFoundException;
import es.ugarrio.arqui.notification.rest.model.ErrorResponse;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import tools.jackson.core.JacksonException.Reference;
import tools.jackson.databind.DatabindException;
import tools.jackson.databind.exc.InvalidFormatException;
import tools.jackson.databind.exc.ValueInstantiationException;

import java.util.Arrays;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Manejador global de excepciones.
 * Centraliza la traduccion de excepciones de dominio y tecnicas
 * al formato estandar ErrorResponse definido en el contrato OpenAPI.
 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    /** El valor rechazado que el creator del enum deja en su mensaje: Unexpected value 'X'. */
    private static final Pattern QUOTED_VALUE = Pattern.compile("'([^']*)'");

    @Value("${spring.profiles.active:local}")
    private String activeProfile;

    @ExceptionHandler(NotificationNotFoundException.class)
    public ResponseEntity<ErrorResponse> handleNotFound(
            NotificationNotFoundException ex, HttpServletRequest request) {
        log.warn("Notificacion no encontrada: {}", ex.getMessage());
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(buildError("NOTIFICATION_NOT_FOUND", ex.getMessage(), List.of(), extractTraceId(request)));
    }

    @ExceptionHandler(IllegalStateException.class)
    public ResponseEntity<ErrorResponse> handleInvalidState(
            IllegalStateException ex, HttpServletRequest request) {
        log.warn("Estado invalido en operacion de notificacion: {}", ex.getMessage());
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(buildError("INVALID_STATE", ex.getMessage(), List.of(), extractTraceId(request)));
    }

    @ExceptionHandler(DomainException.class)
    public ResponseEntity<ErrorResponse> handleDomain(
            DomainException ex, HttpServletRequest request) {
        log.warn("Excepcion de dominio: {}", ex.getMessage());
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(buildError("DOMAIN_ERROR", ex.getMessage(), List.of(), extractTraceId(request)));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ErrorResponse> handleIllegalArgument(
            IllegalArgumentException ex, HttpServletRequest request) {
        log.warn("Argumento invalido: {}", ex.getMessage());
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(buildError("INVALID_ARGUMENT", ex.getMessage(), List.of(), extractTraceId(request)));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponse> handleValidation(
            MethodArgumentNotValidException ex, HttpServletRequest request) {
        List<String> details = ex.getBindingResult().getFieldErrors().stream()
                .map(FieldError::getDefaultMessage)
                .toList();
        log.warn("Error de validacion: {}", details);
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(buildError("VALIDATION_ERROR", "La solicitud contiene campos invalidos", details, extractTraceId(request)));
    }

    /**
     * Cuerpo que Jackson no puede deserializar: un enum con un valor fuera del contrato
     * ("channel": "TELEPATIA"), un tipo que no encaja o un JSON mal formado.
     *
     * Sin este handler cae al catch-all y sale un 500, cuando es un error del cliente:
     * el mismo cuerpo con un campo obligatorio ausente ya respondia 400 por
     * MethodArgumentNotValidException, asi que el codigo dependia de QUE parte del
     * cuerpo estuviera mal. Ahora ambos casos son 400 VALIDATION_ERROR.
     *
     * El detalle nombra el campo y los valores admitidos; nunca la clase Java que
     * fallo al construirse (el catch-all la filtraba en perfiles no productivos).
     */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ErrorResponse> handleUnreadableBody(
            HttpMessageNotReadableException ex, HttpServletRequest request) {
        List<String> details = describeCause(ex.getCause());
        log.warn("Cuerpo de la peticion ilegible: {}", details);
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(buildError("VALIDATION_ERROR", "La solicitud contiene campos invalidos",
                        details, extractTraceId(request)));
    }

    /** Traduce la causa de Jackson a un detalle util para quien llama, sin filtrar tipos internos. */
    private List<String> describeCause(Throwable cause) {
        // Tipo que no encaja (un numero donde se espera una fecha, p. ej.).
        if (cause instanceof InvalidFormatException formatError) {
            return List.of(describeValue(fieldPath(formatError),
                    String.valueOf(formatError.getValue()), formatError.getTargetType()));
        }
        // Enums del contrato: el codegen les pone un @JsonCreator (fromValue) que lanza
        // IllegalArgumentException cuando el valor no existe, y Jackson la envuelve aqui
        // en vez de en InvalidFormatException. Es el caso habitual en este micro.
        if (cause instanceof ValueInstantiationException instantiationError) {
            Class<?> type = instantiationError.getType() == null
                    ? null
                    : instantiationError.getType().getRawClass();
            return List.of(describeValue(fieldPath(instantiationError),
                    rejectedValue(instantiationError), type));
        }
        return List.of("El cuerpo de la peticion no es un JSON valido o no encaja con el contrato");
    }

    /** Detalle accionable: que campo, que valor llego y — si es un enum — cuales se admiten. */
    private String describeValue(String field, String value, Class<?> type) {
        if (type != null && type.isEnum()) {
            String allowed = Arrays.stream(type.getEnumConstants())
                    .map(String::valueOf)
                    .collect(Collectors.joining(", "));
            return "%s: %s no es un valor admitido. Valores validos: %s"
                    .formatted(field, quote(value), allowed);
        }
        return "%s: %s no tiene el formato esperado".formatted(field, quote(value));
    }

    private String quote(String value) {
        return value == null ? "el valor recibido" : "'" + value + "'";
    }

    /**
     * El valor rechazado no viaja como campo en ValueInstantiationException: hay que
     * sacarlo del mensaje del creator ("Unexpected value 'TELEPATIA'"). Si el generador
     * cambiara ese texto, se pierde el valor pero no el resto del detalle.
     */
    private String rejectedValue(Throwable ex) {
        Throwable root = ex.getCause();
        String message = root == null ? null : root.getMessage();
        if (message == null) {
            return null;
        }
        Matcher quoted = QUOTED_VALUE.matcher(message);
        return quoted.find() ? quoted.group(1) : null;
    }

    /** Ruta del campo dentro del JSON: "notifications[0].channel". */
    private String fieldPath(DatabindException ex) {
        StringBuilder path = new StringBuilder();
        for (Reference step : ex.getPath()) {
            if (step.getPropertyName() != null) {
                if (!path.isEmpty()) {
                    path.append('.');
                }
                path.append(step.getPropertyName());
            } else if (step.getIndex() >= 0) {
                path.append('[').append(step.getIndex()).append(']');
            }
        }
        return path.isEmpty() ? "cuerpo" : path.toString();
    }

    /**
     * Fase 6: sin este handler el catch-all de abajo convertiria el 403 en 500.
     * Cubre tanto el AccessDeniedException lanzado por los controllers (userId
     * ajeno) como el AuthorizationDeniedException de @PreAuthorize.
     */
    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ErrorResponse> handleAccessDenied(
            AccessDeniedException ex, HttpServletRequest request) {
        log.warn("Acceso denegado: {}", ex.getMessage());
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(buildError("ACCESS_DENIED", "No tienes permiso para esta operacion",
                        List.of(), extractTraceId(request)));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleGeneric(
            Exception ex, HttpServletRequest request) {
        log.error("Error interno no controlado: {}", ex.getMessage(), ex);
        // En entornos no productivos se incluye el detalle técnico para facilitar el diagnóstico
        List<String> details = isNonProd()
                ? List.of(ex.getClass().getSimpleName() + ": " + ex.getMessage())
                : List.of();
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(buildError("INTERNAL_ERROR", "Error interno del servidor", details, extractTraceId(request)));
    }

    private boolean isNonProd() {
        return activeProfile != null && (activeProfile.contains("local") || activeProfile.contains("dev"));
    }

    private ErrorResponse buildError(String code, String message, List<String> details, String traceId) {
        ErrorResponse error = new ErrorResponse();
        error.setCode(code);
        error.setMessage(message);
        error.setDetails(details);
        error.setTraceId(traceId);
        return error;
    }

    private String extractTraceId(HttpServletRequest request) {
        // 1. MDC populado por Micrometer Tracing (clave estándar OTel/Brave)
        String traceId = MDC.get("traceId");
        if (traceId != null) return traceId;
        // 2. Header propagado por el cliente (B3 propagation)
        traceId = request.getHeader("X-B3-TraceId");
        return traceId != null ? traceId : "N/A";
    }
}
