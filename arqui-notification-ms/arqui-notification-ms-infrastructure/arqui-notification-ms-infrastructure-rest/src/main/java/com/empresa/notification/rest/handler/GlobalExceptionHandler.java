package com.empresa.notification.rest.handler;

import com.empresa.notification.domain.exception.DomainException;
import com.empresa.notification.domain.exception.NotificationNotFoundException;
import com.empresa.notification.rest.model.ErrorResponse;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.List;

/**
 * Manejador global de excepciones.
 * Centraliza la traduccion de excepciones de dominio y tecnicas
 * al formato estandar ErrorResponse definido en el contrato OpenAPI.
 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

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
