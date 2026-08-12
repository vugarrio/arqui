package es.ugarrio.arqui.billing.application.port.out;

/**
 * Numeración correlativa SIN HUECOS por serie (I-1). El contrato exige que la asignación
 * participe de la MISMA transacción que persiste la factura y marca el evento procesado:
 * si la emisión falla, el rollback devuelve el número (por eso no es una SEQUENCE de
 * Postgres — las sequences no participan del rollback; design.md §4).
 */
public interface InvoiceNumberSequence {

    /** Siguiente correlativo de la serie (serializa emisiones de la misma serie). */
    long next(String series);
}
