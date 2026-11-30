package es.ugarrio.arqui.order.application.order.usecase;

import es.ugarrio.arqui.order.application.port.in.order.FindOrdersDueForExpirationUseCase;
import es.ugarrio.arqui.order.application.port.out.persistence.OrderRepository;
import es.ugarrio.arqui.order.domain.shared.OrderId;

import java.time.Clock;
import java.util.List;

public class FindOrdersDueForExpirationUseCaseImpl implements FindOrdersDueForExpirationUseCase {

    private final OrderRepository orderRepository;
    private final Clock clock;

    public FindOrdersDueForExpirationUseCaseImpl(OrderRepository orderRepository, Clock clock) {
        this.orderRepository = orderRepository;
        this.clock = clock;
    }

    @Override
    public List<OrderId> execute(int limit) {
        return orderRepository.findDueForExpiration(clock.instant(), limit);
    }
}
