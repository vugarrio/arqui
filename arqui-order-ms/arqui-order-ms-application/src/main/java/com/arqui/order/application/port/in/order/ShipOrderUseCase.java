package com.arqui.order.application.port.in.order;

import com.arqui.order.domain.order.Order;
import com.arqui.order.domain.shared.OrderId;

/**
 * Backoffice (fase 4): PAID → SHIPPED. La transición estaba modelada en el dominio desde
 * fase 2 (Order.markShipped) sin caso de uso que la invocara; esto la expone al gestor.
 */
public interface ShipOrderUseCase {

    Order execute(OrderId orderId);
}
