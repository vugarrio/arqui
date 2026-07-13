package com.arqui.order.application.order.usecase;

import com.arqui.order.application.port.in.order.ListOrdersAdminUseCase;
import com.arqui.order.application.port.out.persistence.OrderRepository;

public class ListOrdersAdminUseCaseImpl implements ListOrdersAdminUseCase {

    private final OrderRepository orderRepository;

    public ListOrdersAdminUseCaseImpl(OrderRepository orderRepository) {
        this.orderRepository = orderRepository;
    }

    @Override
    public OrdersPage execute(String statusToken, int page, int size) {
        var content = orderRepository.findPageByStatus(statusToken, page, size);
        var total = orderRepository.countByStatus(statusToken);
        return new OrdersPage(content, page, size, total);
    }
}
