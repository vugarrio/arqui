package es.ugarrio.arqui.billing.domain.exception;

/**
 * La factura no existe — o no es visible para quien pregunta: la denegación de dueño
 * ajeno se responde igual que la inexistencia para no filtrar existencia (design.md §6).
 */
public class InvoiceNotFoundException extends RuntimeException {

    public InvoiceNotFoundException(String reference) {
        super("Factura no encontrada: " + reference);
    }
}
