package com.arqui.order.application.order.usecase;

import com.arqui.order.application.port.in.order.DeliverOrderUseCase;
import com.arqui.order.application.port.out.messaging.OrderEventPublisher;
import com.arqui.order.application.port.out.persistence.OrderRepository;
import com.arqui.order.domain.exception.OrderNotFoundException;
import com.arqui.order.domain.order.Order;
import com.arqui.order.domain.shared.OrderId;

import java.time.Clock;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Transición de gestor. La validación de estado (solo desde SHIPPED) la hace el agregado
 * (markDelivered, I-4); el save con @Version cubre la carrera entre dos gestores.
 */
public class DeliverOrderUseCaseImpl implements DeliverOrderUseCase {

    private static final Logger log = LoggerFactory.getLogger(DeliverOrderUseCaseImpl.class);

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
