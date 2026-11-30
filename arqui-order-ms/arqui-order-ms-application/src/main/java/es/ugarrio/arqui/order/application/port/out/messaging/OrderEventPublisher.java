package es.ugarrio.arqui.order.application.port.out.messaging;

import es.ugarrio.arqui.order.domain.order.event.OrderEvent;

import java.util.List;

/**
 * Publicación de OrderPaid/OrderExpired. El adapter (OutboxOrderEventPublisher) escribe
 * filas en la tabla outbox EN LA MISMA TRANSACCIÓN que la transición del pedido (I-10);
 * el relay las publica en arqui.order.events con key = orderId (diseño §5).
 */
public interface OrderEventPublisher {

    void publish(List<OrderEvent> events);
}
