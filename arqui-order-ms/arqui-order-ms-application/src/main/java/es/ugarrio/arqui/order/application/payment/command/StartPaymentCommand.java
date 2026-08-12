package es.ugarrio.arqui.order.application.payment.command;

import es.ugarrio.arqui.order.domain.shared.OrderId;

import java.util.UUID;

/** UC-06/UC-12. userId = quien paga: debe ser el dueño del pedido. */
public record StartPaymentCommand(OrderId orderId, UUID userId) {
}
