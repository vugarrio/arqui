package com.arqui.order.application.port.in.order;

import com.arqui.order.domain.order.Order;
import com.arqui.order.domain.shared.OrderId;

import java.util.UUID;

/**
 * UC-09 (detalle): el pedido de OTRO usuario responde not-found, no forbidden —
 * no se filtra la existencia de pedidos ajenos.
 */
public interface GetOrderUseCase {

    Order execute(OrderId orderId, UUID requesterId);
}
