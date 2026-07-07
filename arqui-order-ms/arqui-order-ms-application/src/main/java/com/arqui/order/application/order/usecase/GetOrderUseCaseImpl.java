package com.arqui.order.application.order.usecase;

import com.arqui.order.application.port.in.order.GetOrderUseCase;
import com.arqui.order.application.port.out.persistence.OrderRepository;
import com.arqui.order.domain.exception.OrderNotFoundException;
import com.arqui.order.domain.order.Order;
import com.arqui.order.domain.shared.OrderId;

import java.util.UUID;

public class GetOrderUseCaseImpl implements GetOrderUseCase {

    private final OrderRepository orderRepository;

    public GetOrderUseCaseImpl(OrderRepository orderRepository) {
        this.orderRepository = orderRepository;
    }

    @Override
    public Order execute(OrderId orderId, UUID requesterId) {
        return orderRepository.findById(orderId)
                // Pedido de otro usuario → not-found: no se filtra la existencia de pedidos ajenos.
                .filter(o -> o.userId().equals(requesterId))
                .orElseThrow(() -> new OrderNotFoundException(orderId.value().toString()));
    }
}
