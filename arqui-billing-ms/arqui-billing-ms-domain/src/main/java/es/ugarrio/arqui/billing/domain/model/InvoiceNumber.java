package es.ugarrio.arqui.billing.domain.model;

import es.ugarrio.arqui.billing.domain.exception.InvalidInvoiceDataException;

/**
 * Número fiscal de la factura: serie (del año de emisión, I-8) + correlativo sin huecos
 * dentro de la serie (I-1). La asignación del correlativo es de infraestructura
 * (InvoiceNumberSequence); este VO solo garantiza la forma.
 */
public record InvoiceNumber(String series, long number) {

    public InvoiceNumber {
        if (series == null || series.isBlank()) {
            throw new InvalidInvoiceDataException("La serie de la factura es obligatoria");
        }
        if (number <= 0) {
            throw new InvalidInvoiceDataException("El número de factura debe ser positivo: " + number);
        }
    }

    /** Representación completa para documentos y nombres de fichero: {@code F2026-000123}. */
    public String formatted() {
        return "%s-%06d".formatted(series, number);
    }
}
