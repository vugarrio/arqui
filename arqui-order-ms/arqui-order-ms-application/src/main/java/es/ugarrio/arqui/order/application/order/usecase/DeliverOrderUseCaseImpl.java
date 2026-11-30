package es.ugarrio.arqui.order.application.order.usecase;

import es.ugarrio.arqui.order.application.port.in.order.DeliverOrderUseCase;
import es.ugarrio.arqui.order.application.port.out.messaging.OrderEventPublisher;
import es.ugarrio.arqui.order.application.port.out.persistence.OrderRepository;
import es.ugarrio.arqui.order.domain.exception.OrderNotFoundException;
import es.ugarrio.arqui.order.domain.order.Order;
import es.ugarrio.arqui.order.domain.shared.OrderId;

import java.time.Clock;

import lombok.extern.slf4j.Slf4j;

/**
 * Transición de gestor. La validación de estado (solo desde SHIPPED) la hace el agregado
 * (markDelivered, I-4); el save con @Version cubre la carrera entre dos gestores.
 */
@Slf4j
public class DeliverOrderUseCaseImpl implements DeliverOrderUseCase {

    private final OrderRepository orderRepository;
    private final OrderEventPublisher orderEventPublisher;
    private final Clock clock;

    public DeliverOrderUseCaseImpl(OrderRepository orderRepository,
                                   OrderEventPublisher orderEventPublisher,
                                   Clock clock) {
        this.orderRepository = orderRepository;
        this.orderEventPublisher = orderEventPublisher;
        this.clock = clock;
    }

    @Override
    public Order execute(OrderId orderId) {
        var order = orderRepository.findById(orderId)
                .orElseThrow(() -> new OrderNotFoundException(orderId.value().toString()));
        order.markDelivered(clock.instant()); // emite OrderDelivered (fase 5)
        var saved = orderRepository.save(order);
        orderEventPublisher.publish(order.pullDomainEvents()); // outbox, misma tx (I-10)
        log.info("Pedido {} → DELIVERED (backoffice)", orderId.value());
        return saved;
    }
}
