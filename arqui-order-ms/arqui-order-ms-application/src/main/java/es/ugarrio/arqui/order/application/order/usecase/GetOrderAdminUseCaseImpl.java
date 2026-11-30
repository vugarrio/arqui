package es.ugarrio.arqui.order.application.order.usecase;

import es.ugarrio.arqui.order.application.port.in.order.GetOrderAdminUseCase;
import es.ugarrio.arqui.order.application.port.out.persistence.OrderRepository;
import es.ugarrio.arqui.order.domain.exception.OrderNotFoundException;
import es.ugarrio.arqui.order.domain.order.Order;
import es.ugarrio.arqui.order.domain.shared.OrderId;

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
