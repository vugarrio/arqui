package com.arqui.order.application.order.usecase;

import com.arqui.order.application.port.in.order.ListMyOrdersUseCase;
import com.arqui.order.application.port.out.persistence.OrderRepository;
import com.arqui.order.domain.order.Order;

import java.util.List;
import java.util.UUID;

public class ListMyOrdersUseCaseImpl implements ListMyOrdersUseCase {

    private final OrderRepository orderRepository;

    public ListMyOrdersUseCaseImpl(OrderRepository orderRepository) {
        this.orderRepository = orderRepository;
    }

    @Override
    public List<Order> execute(UUID userId) {
        return orderRepository.findByUserId(userId);
    }
}
