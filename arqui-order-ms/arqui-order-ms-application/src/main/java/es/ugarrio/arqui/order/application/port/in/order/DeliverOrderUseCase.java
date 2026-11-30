package es.ugarrio.arqui.order.application.port.in.order;

import es.ugarrio.arqui.order.domain.order.Order;
import es.ugarrio.arqui.order.domain.shared.OrderId;

/**
 * Backoffice (fase 4): SHIPPED → DELIVERED. Solo pedidos con líneas físicas — un 100 %
 * digital nunca pasa por SHIPPED (entrega directa al pagar, A-7).
 */
public interface DeliverOrderUseCase {

    Order execute(OrderId orderId);
}
