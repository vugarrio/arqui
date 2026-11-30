package es.ugarrio.arqui.order.domain.order.event;

import es.ugarrio.arqui.order.domain.shared.Money;
import es.ugarrio.arqui.order.domain.shared.OrderId;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * El pedido expiró sin pago (UC-08). Sin consumidor en fase 2; futuro: notification-ms
 * ("tu reserva expiró") y analítica de abandono. Líneas mínimas: quien quiera la ficha
 * completa tiene su réplica. Contrato: contracts/order-expired.v1.schema.json.
 */
public record OrderExpired(OrderId orderId, UUID userId, Instant expiredAt, Money total,
                           List<Line> lines) implements OrderEvent {

    public record Line(UUID productId, String sku, String name, int quantity) {
    }

    public OrderExpired {
        lines = List.copyOf(lines);
    }
}
