package es.ugarrio.arqui.billing.domain.exception;

/** Violación de invariante al construir la factura o sus VOs (design.md §3). */
public class InvalidInvoiceDataException extends RuntimeException {

    public InvalidInvoiceDataException(String message) {
        super(message);
    }
}
