package es.ugarrio.arqui.order.application.order.command;

import es.ugarrio.arqui.order.domain.shared.OrderId;

/**
 * El hecho que cruza la frontera payment → order (I-18): "el pedido X tuvo este
 * desenlace". Sin intentId, sin códigos del banco, sin máquina de estados del pago:
 * el pedido no la conoce.
 */
public record PaymentOutcomeCommand(OrderId orderId, PaymentOutcome outcome) {

    public enum PaymentOutcome {
        AUTHORIZED,
        REJECTED_RECOVERABLE,
        REJECTED_DEFINITIVE
    }
}
