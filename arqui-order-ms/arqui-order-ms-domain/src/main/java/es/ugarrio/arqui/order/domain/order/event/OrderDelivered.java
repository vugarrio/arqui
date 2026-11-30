package es.ugarrio.arqui.order.domain.order.event;

import es.ugarrio.arqui.order.domain.shared.OrderId;

import java.time.Instant;
import java.util.UUID;

/**
 * El gestor marcó el pedido como entregado (backoffice, fase 4; evento en fase 5).
 * Consumidor: notification-ms (push web "tu pedido ha sido entregado"). Payload mínimo:
 * quien quiera la ficha completa tiene su réplica. Lleva userId, NUNCA email (sin PII
 * en el bus). Contrato: contracts/order-delivered.v1.schema.json.
 */
public record OrderDelivered(OrderId orderId, UUID userId, Instant deliveredAt) implements OrderEvent {
}
