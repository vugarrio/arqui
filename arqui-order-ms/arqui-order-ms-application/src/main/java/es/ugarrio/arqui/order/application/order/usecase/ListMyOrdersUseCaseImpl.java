package es.ugarrio.arqui.order.application.order.usecase;

import es.ugarrio.arqui.order.application.port.in.order.ListMyOrdersUseCase;
import es.ugarrio.arqui.order.application.port.out.persistence.OrderRepository;
import es.ugarrio.arqui.order.domain.order.Order;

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
