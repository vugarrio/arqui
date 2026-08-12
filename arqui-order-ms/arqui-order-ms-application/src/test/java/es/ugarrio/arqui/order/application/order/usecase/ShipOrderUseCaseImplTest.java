package es.ugarrio.arqui.order.application.order.usecase;

import es.ugarrio.arqui.order.application.fixture.OrderTestFixture;
import es.ugarrio.arqui.order.application.port.out.messaging.OrderEventPublisher;
import es.ugarrio.arqui.order.application.port.out.persistence.OrderRepository;
import es.ugarrio.arqui.order.domain.exception.OrderNotFoundException;
import es.ugarrio.arqui.order.domain.order.event.OrderShipped;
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
 * ShipOrder (backoffice): además de la transición PAID → SHIPPED, el caso de uso debe
 * publicar OrderShipped por el port de outbox (fase 5: push web). La transacción la
 * aporta el proxy de BeanConfiguration; aquí se verifica que el publish ocurre con el
 * evento correcto.
 */
@ExtendWith(MockitoExtension.class)
class ShipOrderUseCaseImplTest {

    private static final Instant NOW = Instant.parse("2026-07-16T10:00:00Z");

    @Mock
    private OrderRepository orderRepository;

    @Mock
    private OrderEventPublisher orderEventPublisher;

    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);

    @Test
    @DisplayName("execute publica OrderShipped por el port de outbox")
    void executePublishesOrderShipped() {
        var order = OrderTestFixture.paidPhysicalOrder();
        when(orderRepository.findById(order.id())).thenReturn(Optional.of(order));
        when(orderRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        var useCase = new ShipOrderUseCaseImpl(orderRepository, orderEventPublisher, clock);
        useCase.execute(order.id());

        verify(orderEventPublisher).publish(argThat(events ->
                events.size() == 1 && events.getFirst() instanceof OrderShipped shipped
                        && shipped.orderId().equals(order.id())
                        && shipped.shippedAt().equals(NOW)));
    }

    @Test
    @DisplayName("pedido inexistente → OrderNotFoundException y no se publica nada")
    void missingOrderPublishesNothing() {
        var orderId = OrderId.newId();
        when(orderRepository.findById(orderId)).thenReturn(Optional.empty());

        var useCase = new ShipOrderUseCaseImpl(orderRepository, orderEventPublisher, clock);

        assertThatThrownBy(() -> useCase.execute(orderId))
                .isInstanceOf(OrderNotFoundException.class);
        verifyNoInteractions(orderEventPublisher);
    }
}
