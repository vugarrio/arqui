package es.ugarrio.arqui.billing.application.port.in;

import es.ugarrio.arqui.billing.application.invoicing.command.IssueInvoiceCommand;

/**
 * Emisión de la factura al consumir OrderPaid (design.md §5). Idempotente por partida
 * doble: eventId en processed_events (I-7) y unicidad de orderId (I-2). El bootstrap envuelve
 * la implementación en UNA transacción: número, factura y marca de procesado, o nada.
 */
public interface IssueInvoiceUseCase {

    Result execute(IssueInvoiceCommand command);

    /** Desenlace, para el log del consumer: los tres son éxito (ack), no error. */
    enum Result { ISSUED, DUPLICATE_EVENT, ALREADY_INVOICED }
}
