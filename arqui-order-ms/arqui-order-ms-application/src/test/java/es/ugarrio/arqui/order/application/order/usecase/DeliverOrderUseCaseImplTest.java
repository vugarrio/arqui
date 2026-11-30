package es.ugarrio.arqui.order.application.order.usecase;

import es.ugarrio.arqui.order.application.fixture.OrderTestFixture;
import es.ugarrio.arqui.order.application.port.out.messaging.OrderEventPublisher;
import es.ugarrio.arqui.order.application.port.out.persistence.OrderRepository;
import es.ugarrio.arqui.order.domain.exception.OrderNotFoundException;
import es.ugarrio.arqui.order.domain.order.event.OrderDelivered;
import es.ugarrio.arqui.order.domain.shared.OrderId;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * DeliverOrder (backoffice): además de la transición SHIPPED → DELIVERED, el caso de uso
 * debe publicar OrderDelivered por el port de outbox (fase 5: push web). Gemelo de
 * ShipOrderUseCaseImplTest.
 */
@ExtendWith(MockitoExtension.class)
class DeliverOrderUseCaseImplTest {

    private static final Instant NOW = Instant.parse("2026-07-16T10:00:00Z");

    @Mock
    private OrderRepository orderRepository;

    @Mock
    private OrderEventPublisher orderEventPublisher;

    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);

    @Test
    @DisplayName("execute publica OrderDelivered por el port de outbox")
    void executePublishesOrderDelivered() {
        var order = OrderTestFixture.shippedPhysicalOrder();
        when(orderRepository.findById(order.id())).thenReturn(Optional.of(order));
        when(orderRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        var useCase = new DeliverOrderUseCaseImpl(orderRepository, orderEventPublisher, clock);
        useCase.execute(order.id());

        verify(orderEventPublisher).publish(argThat(events ->
                events.size() == 1 && events.getFirst() instanceof OrderDelivered delivered
                        && delivered.orderId().equals(order.id())
                        && delivered.deliveredAt().equals(NOW)));
    }

    @Test
    @DisplayName("pedido inexistente → OrderNotFoundException y no se publica nada")
    void missingOrderPublishesNothing() {
        var orderId = OrderId.newId();
        when(orderRepository.findById(orderId)).thenReturn(Optional.empty());

        var useCase = new DeliverOrderUseCaseImpl(orderRepository, orderEventPublisher, clock);

        assertThatThrownBy(() -> useCase.execute(orderId))
                .isInstanceOf(OrderNotFoundException.class);
        verifyNoInteractions(orderEventPublisher);
    }
}
