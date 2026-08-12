package es.ugarrio.arqui.order.domain.order.event;

import es.ugarrio.arqui.order.domain.shared.OrderId;

import java.time.Instant;
import java.util.UUID;

/**
 * El gestor marcó el pedido como enviado (backoffice, fase 4; evento en fase 5).
 * Consumidor: notification-ms (push web "tu pedido está en camino"). Payload mínimo:
 * quien quiera la ficha completa tiene su réplica. Lleva userId, NUNCA email (sin PII
 * en el bus). Contrato: contracts/order-shipped.v1.schema.json.
 */
public record OrderShipped(OrderId orderId, UUID userId, Instant shippedAt) implements OrderEvent {
}
