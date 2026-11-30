package es.ugarrio.arqui.billing.application.invoicing.command;

import es.ugarrio.arqui.billing.domain.model.DiscountSnapshot;
import es.ugarrio.arqui.billing.domain.model.InvoiceLine;
import es.ugarrio.arqui.billing.domain.model.Money;
import es.ugarrio.arqui.billing.domain.model.TaxLine;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Todo lo que la emisión necesita, ya traducido del evento OrderPaid v1/v2 a VOs del
 * dominio (el adapter de messaging hace el parse; los compact constructors de los VOs
 * validan la forma). {@code discount} es null con v1 o pedido sin cupón.
 */
public record IssueInvoiceCommand(
        UUID eventId,
        UUID orderId,
        UUID userId,
        Instant paidAt,
        Money total,
        Money taxTotal,
        List<TaxLine> taxBreakdown,
        DiscountSnapshot discount,
        List<InvoiceLine> lines) {
}
