package es.ugarrio.arqui.order.application.port.in.order;

import es.ugarrio.arqui.order.domain.order.Order;

import java.util.List;
import java.util.UUID;

/** UC-09 (listado): mis pedidos, más recientes primero. */
public interface ListMyOrdersUseCase {

    List<Order> execute(UUID userId);
}
