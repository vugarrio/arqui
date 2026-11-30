package es.ugarrio.arqui.order.infrastructure.rest.exception;

import es.ugarrio.arqui.order.domain.exception.CouponCodeTakenException;
import es.ugarrio.arqui.order.domain.exception.CouponNotFoundException;
import es.ugarrio.arqui.order.domain.exception.CouponRejectedException;
import es.ugarrio.arqui.order.domain.exception.InsufficientStockException;
import es.ugarrio.arqui.order.domain.exception.InvalidCouponDataException;
import es.ugarrio.arqui.order.domain.exception.InvalidOrderDataException;
import es.ugarrio.arqui.order.domain.exception.InvalidOrderStateException;
import es.ugarrio.arqui.order.domain.exception.InvalidPaymentStateException;
import es.ugarrio.arqui.order.domain.exception.InvalidStockOperationException;
import es.ugarrio.arqui.order.domain.exception.OrderException;
import es.ugarrio.arqui.order.domain.exception.OrderNotFoundException;
import es.ugarrio.arqui.order.domain.exception.PaymentAlreadyInFlightException;
import es.ugarrio.arqui.order.domain.exception.PaymentIntentNotFoundException;
import es.ugarrio.arqui.order.domain.exception.ProductNotPurchasableException;
import es.ugarrio.arqui.order.domain.exception.StockItemNotFoundException;
import es.ugarrio.arqui.order.infrastructure.rest.model.CouponRejectedResponse;
import es.ugarrio.arqui.order.infrastructure.rest.model.ErrorResponse;
import es.ugarrio.arqui.order.infrastructure.rest.model.InsufficientStockResponse;
import es.ugarrio.arqui.order.infrastructure.rest.model.UnpurchasableLinesResponse;
import es.ugarrio.arqui.order.infrastructure.rest.model.UnpurchasableLinesResponseAllOfLines;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.server.ResponseStatusException;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;

/**
 * Errores estandarizados con el DTO común del contrato (status + code + message + timestamp).
 * El mapeo de las excepciones de dominio es un switch EXHAUSTIVO sobre el sealed
 * {@link OrderException}: añadir una excepción nueva rompe esta compilación — a propósito.
 *
 * Superficie de checkout (decisión de negocio 3 del PO): líneas no comprables → 409 con las
 * líneas ofensivas (DISCONTINUED/NOT_FOUND); stock insuficiente → 409 con producto y
 * disponible; carrito vacío o dirección incoherente → 422.
 */
@RestControllerAdvice
@Slf4j
public class RestExceptionHandler {

    @ExceptionHandler(OrderException.class)
    public ResponseEntity<Object> handleDomainException(OrderException exception) {
        return switch (exception) {
            case InvalidOrderDataException e -> error(HttpStatus.UNPROCESSABLE_ENTITY, "INVALID_ORDER_DATA", e.getMessage());
            case ProductNotPurchasableException e -> unpurchasable(e);
            case InsufficientStockException e -> insufficientStock(e);
            case InvalidOrderStateException e -> error(HttpStatus.CONFLICT, "INVALID_STATE_TRANSITION", e.getMessage());
            case InvalidPaymentStateException e -> error(HttpStatus.CONFLICT, "INVALID_PAYMENT_STATE", e.getMessage());
            case InvalidStockOperationException e -> error(HttpStatus.CONFLICT, "INVALID_STOCK_OPERATION", e.getMessage());
            case PaymentAlreadyInFlightException e -> error(HttpStatus.CONFLICT, "PAYMENT_ALREADY_IN_FLIGHT", e.getMessage());
            case OrderNotFoundException e -> error(HttpStatus.NOT_FOUND, "ORDER_NOT_FOUND", e.getMessage());
            case StockItemNotFoundException e -> error(HttpStatus.NOT_FOUND, "STOCK_ITEM_NOT_FOUND", e.getMessage());
            case PaymentIntentNotFoundException e -> error(HttpStatus.NOT_FOUND, "PAYMENT_INTENT_NOT_FOUND", e.getMessage());
            // Cupones (fase 4): el canje rechazado aborta el checkout entero (I-19) → 409 con reason
            case CouponRejectedException e -> couponRejected(e);
            case CouponNotFoundException e -> error(HttpStatus.NOT_FOUND, "COUPON_NOT_FOUND", e.getMessage());
            case CouponCodeTakenException e -> error(HttpStatus.CONFLICT, "COUPON_CODE_TAKEN", e.getMessage());
            case InvalidCouponDataException e -> error(HttpStatus.UNPROCESSABLE_ENTITY, "INVALID_COUPON_DATA", e.getMessage());
        };
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Object> handleBodyValidation(MethodArgumentNotValidException exception) {
        var detail = exception.getBindingResult().getFieldErrors().stream()
                .map(fieldError -> fieldError.getField() + ": " + fieldError.getDefaultMessage())
                .sorted()
                .reduce((a, b) -> a + "; " + b)
                .orElse("Datos de entrada inválidos");
        return error(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", detail);
    }

    @ExceptionHandler(HandlerMethodValidationException.class)
    public ResponseEntity<Object> handleParamValidation(HandlerMethodValidationException exception) {
        return error(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", exception.getReason());
    }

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
                "El recurso fue modificado por otra operación concurrente; recarga y reintenta");
    }

    /** Errores con status HTTP explícito (p. ej. 401 del HMAC del callback). */
    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Object> handleResponseStatus(ResponseStatusException exception) {
        var status = HttpStatus.resolve(exception.getStatusCode().value());
        return error(status == null ? HttpStatus.INTERNAL_SERVER_ERROR : status,
                statusCode(status), exception.getReason());
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<Object> handleUnexpected(Exception exception) {
        if (exception instanceof org.springframework.web.ErrorResponse springError) {
            var status = HttpStatus.resolve(springError.getStatusCode().value());
            return error(status == null ? HttpStatus.INTERNAL_SERVER_ERROR : status,
                    statusCode(status), exception.getMessage());
        }
        log.error("Error no controlado", exception);
        return error(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR", "Error interno del servidor");
    }

    // ------------------------------------------------------------------ privados

    private static ResponseEntity<Object> unpurchasable(ProductNotPurchasableException exception) {
        var lines = exception.productIds().stream()
                .map(id -> {
                    var line = new UnpurchasableLinesResponseAllOfLines();
                    line.setProductId(id);
                    // La réplica no distingue en la excepción: se reporta como descatalogado (motivo más común).
                    line.setReason(UnpurchasableLinesResponseAllOfLines.ReasonEnum.DISCONTINUED);
                    return line;
                })
                .toList();
        var body = new UnpurchasableLinesResponse()
                .status(HttpStatus.CONFLICT.value())
                .code("UNPURCHASABLE_LINES")
                .message(exception.getMessage())
                .timestamp(now());
        body.setLines(lines);
        return ResponseEntity.status(HttpStatus.CONFLICT).body(body);
    }

    private static ResponseEntity<Object> couponRejected(CouponRejectedException exception) {
        var body = new CouponRejectedResponse()
                .status(HttpStatus.CONFLICT.value())
                .code("COUPON_REJECTED")
                .message(exception.getMessage())
                .timestamp(now());
        body.setReason(CouponRejectedResponse.ReasonEnum.fromValue(exception.reasonCode()));
        return ResponseEntity.status(HttpStatus.CONFLICT).body(body);
    }

    private static ResponseEntity<Object> insufficientStock(InsufficientStockException exception) {
        var body = new InsufficientStockResponse()
                .status(HttpStatus.CONFLICT.value())
                .code("INSUFFICIENT_STOCK")
                .message(exception.getMessage())
                .timestamp(now())
                .productId(exception.productId())
                .requested(exception.requested())
                .available(exception.available());
        return ResponseEntity.status(HttpStatus.CONFLICT).body(body);
    }

    private static ResponseEntity<Object> error(HttpStatus status, String code, String message) {
        var body = new ErrorResponse()
                .status(status.value())
                .code(code)
                .message(message)
                .timestamp(now());
        return ResponseEntity.status(status).body(body);
    }

    private static String statusCode(HttpStatus status) {
        if (status == null) {
            return "INTERNAL_ERROR";
        }
        return switch (status) {
            case UNAUTHORIZED -> "UNAUTHORIZED";
            case FORBIDDEN -> "FORBIDDEN";
            case NOT_FOUND -> "NOT_FOUND";
            case CONFLICT -> "CONFLICT";
            default -> "VALIDATION_ERROR";
        };
    }

    private static OffsetDateTime now() {
        return OffsetDateTime.now(ZoneOffset.UTC);
    }
}
