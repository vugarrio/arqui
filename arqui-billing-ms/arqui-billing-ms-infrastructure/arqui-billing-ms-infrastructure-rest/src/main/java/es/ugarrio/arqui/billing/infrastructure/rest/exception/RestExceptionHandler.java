package es.ugarrio.arqui.billing.infrastructure.rest.exception;

import es.ugarrio.arqui.billing.domain.exception.InvoiceNotFoundException;
import es.ugarrio.arqui.billing.infrastructure.rest.model.ErrorResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.time.OffsetDateTime;

/**
 * Traducción de excepciones al ErrorResponse del contrato. InvoiceNotFoundException
 * cubre TAMBIÉN la factura ajena (design.md §6: mismo 404, no se filtra existencia)
 * y el "generándose" de by-order (consistencia eventual: la web reintenta).
 */
@RestControllerAdvice
public class RestExceptionHandler {

    @ExceptionHandler(InvoiceNotFoundException.class)
    public ResponseEntity<ErrorResponse> invoiceNotFound(InvoiceNotFoundException exception) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(new ErrorResponse()
                        .status(HttpStatus.NOT_FOUND.value())
                        .code("INVOICE_NOT_FOUND")
                        .message(exception.getMessage())
                        .timestamp(OffsetDateTime.now()));
    }
}
