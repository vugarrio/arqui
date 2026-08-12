package es.ugarrio.arqui.notification.usecase;

import java.time.Instant;
import java.util.UUID;

/**
 * Hito de estado del pedido (fase 5): OrderShipped u OrderDelivered de arqui.order.events.
 * Genera notificación de canal Web (push in-app); no hay email para estos hitos.
 *
 * Lo construye el adapter de messaging a partir del envelope Kafka (OrderStatusEnvelope).
 * El eventId es la clave de idempotencia, igual que en ProcessOrderPaidCommand.
 */
public record ProcessOrderStatusCommand(
        UUID eventId,
        UUID orderId,
        UUID userId,
        Instant occurredOn,
        Milestone milestone) {

    public enum Milestone { SHIPPED, DELIVERED }

    public ProcessOrderStatusCommand {
        if (eventId == null) throw new IllegalArgumentException("eventId es obligatorio");
        if (orderId == null) throw new IllegalArgumentException("orderId es obligatorio");
        if (userId == null) throw new IllegalArgumentException("userId es obligatorio");
        if (occurredOn == null) throw new IllegalArgumentException("occurredOn es obligatorio");
        if (milestone == null) throw new IllegalArgumentException("milestone es obligatorio");
    }
}
