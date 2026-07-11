package com.arqui.product.infrastructure.rest.exception;

import com.arqui.product.domain.exception.DuplicateSkuException;
import com.arqui.product.domain.exception.InvalidProductDataException;
import com.arqui.product.domain.exception.InvalidProductStateException;
import com.arqui.product.domain.exception.ProductException;
import com.arqui.product.domain.exception.ProductNotFoundException;
import com.arqui.product.domain.exception.ProductNotPublishableException;
import com.arqui.product.infrastructure.rest.model.ErrorResponse;
import com.arqui.product.infrastructure.rest.model.ProductNotPublishableResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;

/**
 * Errores centralizados con el DTO común del contrato (status + code + message + timestamp).
 * El mapeo de las excepciones de dominio es un switch EXHAUSTIVO sobre la jerarquía sellada
 * {@link ProductException}: añadir una excepción nueva rompe esta compilación — a propósito.
 */
@RestControllerAdvice
public class RestExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(RestExceptionHandler.class);

    @ExceptionHandler(ProductException.class)
    public ResponseEntity<Object> handleDomainException(ProductException exception) {
        return switch (exception) {
            case InvalidProductDataException e -> error(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", e.getMessage());
            case DuplicateSkuException e -> error(HttpStatus.CONFLICT, "DUPLICATE_SKU", e.getMessage());
            case InvalidProductStateException e ->
                    error(HttpStatus.CONFLICT, "INVALID_STATE_TRANSITION", e.getMessage());
            case ProductNotFoundException e -> error(HttpStatus.NOT_FOUND, "PRODUCT_NOT_FOUND", e.getMessage());
            case ProductNotPublishableException e -> notPublishable(e);
        };
    }

    /** Bean Validation sobre el body generado (jakarta.validation en los DTOs del codegen). */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Object> handleBodyValidation(MethodArgumentNotValidException exception) {
        var detail = exception.getBindingResult().getFieldErrors().stream()
                .map(fieldError -> fieldError.getField() + ": " + fieldError.getDefaultMessage())
                .sorted()
                .reduce((a, b) -> a + "; " + b)
                .orElse("Datos de entrada inválidos");
        return error(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", detail);
    }

    /** Validación de parámetros de método (query/header) — Spring 7. */
    @ExceptionHandler(HandlerMethodValidationException.class)
    public ResponseEntity<Object> handleParamValidation(HandlerMethodValidationException exception) {
        return error(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", exception.getReason());
    }

    /** Cabecera obligatoria ausente (x-user-id la inyecta el gateway; en directo debe enviarse). */
    @ExceptionHandler(MissingRequestHeaderException.class)
    public ResponseEntity<Object> handleMissingHeader(MissingRequestHeaderException exception) {
        return error(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR",
                "Falta la cabecera obligatoria '" + exception.getHeaderName() + "'");
    }

    /** Edición concurrente perdedora (@Version): el cliente debe recargar y reintentar. */
    @ExceptionHandler(OptimisticLockingFailureException.class)
    public ResponseEntity<Object> handleOptimisticLock(OptimisticLockingFailureException exception) {
        log.warn("Conflicto de edición concurrente: {}", exception.getMessage());
        return error(HttpStatus.CONFLICT, "CONFLICT",
                "El producto fue modificado por otra operación concurrente; recarga y reintenta");
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<Object> handleUnexpected(Exception exception) {
        // Las excepciones que ya llevan su status HTTP (404 de ruta, 405, 406...) se respetan
        if (exception instanceof org.springframework.web.ErrorResponse springError) {
            var status = HttpStatus.resolve(springError.getStatusCode().value());
            return error(status == null ? HttpStatus.INTERNAL_SERVER_ERROR : status,
                    status == HttpStatus.NOT_FOUND ? "PRODUCT_NOT_FOUND" : "VALIDATION_ERROR",
                    exception.getMessage());
        }
        log.error("Error no controlado", exception);
        return error(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR", "Error interno del servidor");
    }

    // ------------------------------------------------------------------ privados

    private static ResponseEntity<Object> notPublishable(ProductNotPublishableException exception) {
        var body = new ProductNotPublishableResponse()
                .status(HttpStatus.UNPROCESSABLE_ENTITY.value())
                .code("PRODUCT_NOT_PUBLISHABLE")
                .message(exception.getMessage())
                .timestamp(now())
                .missing(exception.missingRequirements());
        return ResponseEntity.unprocessableEntity().body(body);
    }

    private static ResponseEntity<Object> error(HttpStatus status, String code, String message) {
        var body = new ErrorResponse()
                .status(status.value())
                .code(code)
                .message(message)
                .timestamp(now());
        return ResponseEntity.status(status).body(body);
    }

    private static OffsetDateTime now() {
        return OffsetDateTime.now(ZoneOffset.UTC);
    }
}
