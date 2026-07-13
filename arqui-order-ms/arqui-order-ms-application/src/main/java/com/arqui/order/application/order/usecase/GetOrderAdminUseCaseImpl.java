package com.arqui.order.application.order.usecase;

import com.arqui.order.application.port.in.order.GetOrderAdminUseCase;
import com.arqui.order.application.port.out.persistence.OrderRepository;
import com.arqui.order.domain.exception.OrderNotFoundException;
import com.arqui.order.domain.order.Order;
import com.arqui.order.domain.shared.OrderId;

public class GetOrderAdminUseCaseImpl implements GetOrderAdminUseCase {

    private final OrderRepository orderRepository;

    public GetOrderAdminUseCaseImpl(OrderRepository orderRepository) {
        this.orderRepository = orderRepository;
    }

    @Override
    public Order execute(OrderId orderId) {
        return orderRepository.findById(orderId)
                .orElseThrow(() -> new OrderNotFoundException(orderId.value().toString()));
    }
}
