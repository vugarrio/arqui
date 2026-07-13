package com.arqui.order.application.port.in.order;

import com.arqui.order.domain.order.Order;
import com.arqui.order.domain.shared.OrderId;

/**
 * Backoffice (fase 4): detalle sin comprobación de dueño — el rol ADMIN ya pasó el edge
 * y la cadena de seguridad de /api/admin/**.
 */
public interface GetOrderAdminUseCase {

    Order execute(OrderId orderId);
}
