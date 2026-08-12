package es.ugarrio.arqui.order.domain.order;

import es.ugarrio.arqui.order.domain.exception.InvalidOrderDataException;
import es.ugarrio.arqui.order.domain.exception.InvalidOrderStateException;
import es.ugarrio.arqui.order.domain.fixture.OrderFixture;
import es.ugarrio.arqui.order.domain.order.event.OrderDelivered;
import es.ugarrio.arqui.order.domain.order.event.OrderExpired;
import es.ugarrio.arqui.order.domain.order.event.OrderPaid;
import es.ugarrio.arqui.order.domain.order.event.OrderShipped;
import es.ugarrio.arqui.order.domain.shared.OrderId;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import java.util.UUID;

import static es.ugarrio.arqui.order.domain.fixture.OrderFixture.NOW;
import static es.ugarrio.arqui.order.domain.fixture.OrderFixture.PAYMENT_WINDOW;
import static es.ugarrio.arqui.order.domain.fixture.OrderFixture.USER_ID;
import static es.ugarrio.arqui.order.domain.fixture.OrderFixture.address;
import static es.ugarrio.arqui.order.domain.fixture.OrderFixture.digitalLine;
import static es.ugarrio.arqui.order.domain.fixture.OrderFixture.physicalLine;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Máquina de estados y reglas de checkout del agregado Order (I-1..I-10, I-14).
 * Sin Spring, sin Mockito: dominio puro.
 */
class OrderTest {

    @Nested
    @DisplayName("Checkout (UC-05)")
    class Checkout {

        @Test
        @DisplayName("un pedido físico válido nace en PENDING_PAYMENT con expiresAt = now + ventana")
        void physicalOrderStartsPendingPayment() {
            var order = OrderFixture.pendingPhysicalOrder();

            assertThat(order.status()).isInstanceOf(OrderStatus.PendingPayment.class);
            assertThat(order.expiresAt()).isEqualTo(NOW.plus(PAYMENT_WINDOW));
            assertThat(order.isChargeable()).isTrue();
        }

        @Test
        @DisplayName("I-1: un pedido sin líneas se rechaza")
        void emptyOrderRejected() {
            assertThatThrownBy(() -> Order.checkout(OrderId.newId(), USER_ID, List.of(),
                    address(), "idem", NOW, PAYMENT_WINDOW))
                    .isInstanceOf(InvalidOrderDataException.class)
                    .hasMessageContaining("al menos una línea");
        }

        @Test
        @DisplayName("I-1: líneas null se rechazan")
        void nullLinesRejected() {
            assertThatThrownBy(() -> Order.checkout(OrderId.newId(), USER_ID, null,
                    address(), "idem", NOW, PAYMENT_WINDOW))
                    .isInstanceOf(InvalidOrderDataException.class);
        }

        @Test
        @DisplayName("userId obligatorio")
        void userIdRequired() {
            assertThatThrownBy(() -> Order.checkout(OrderId.newId(), null, List.of(physicalLine()),
                    address(), "idem", NOW, PAYMENT_WINDOW))
                    .isInstanceOf(InvalidOrderDataException.class)
                    .hasMessageContaining("userId");
        }

        @Test
        @DisplayName("I-14: el checkout exige clave de idempotencia no vacía")
        void idempotencyKeyRequired() {
            assertThatThrownBy(() -> Order.checkout(OrderId.newId(), USER_ID, List.of(physicalLine()),
                    address(), "  ", NOW, PAYMENT_WINDOW))
                    .isInstanceOf(InvalidOrderDataException.class)
                    .hasMessageContaining("idempotencia");
        }

        @Test
        @DisplayName("la ventana de pago debe ser positiva (cero se rechaza)")
        void zeroPaymentWindowRejected() {
            assertThatThrownBy(() -> Order.checkout(OrderId.newId(), USER_ID, List.of(physicalLine()),
                    address(), "idem", NOW, Duration.ZERO))
                    .isInstanceOf(InvalidOrderDataException.class);
        }

        @Test
        @DisplayName("la ventana de pago negativa se rechaza")
        void negativePaymentWindowRejected() {
            assertThatThrownBy(() -> Order.checkout(OrderId.newId(), USER_ID, List.of(physicalLine()),
                    address(), "idem", NOW, Duration.ofMinutes(-1)))
                    .isInstanceOf(InvalidOrderDataException.class);
        }

        @Test
        @DisplayName("I-9: un pedido con línea física exige dirección de envío")
        void physicalRequiresAddress() {
            assertThatThrownBy(() -> Order.checkout(OrderId.newId(), USER_ID, List.of(physicalLine()),
                    null, "idem", NOW, PAYMENT_WINDOW))
                    .isInstanceOf(InvalidOrderDataException.class)
                    .hasMessageContaining("dirección");
        }

        @Test
        @DisplayName("I-9: un pedido 100 % digital NO lleva dirección")
        void digitalMustNotCarryAddress() {
            assertThatThrownBy(() -> Order.checkout(OrderId.newId(), USER_ID, List.of(digitalLine()),
                    address(), "idem", NOW, PAYMENT_WINDOW))
                    .isInstanceOf(InvalidOrderDataException.class)
                    .hasMessageContaining("digital");
        }

        @Test
        @DisplayName("I-9: un pedido 100 % digital sin dirección es válido")
        void digitalWithoutAddressIsValid() {
            var order = OrderFixture.pendingDigitalOrder();
            assertThat(order.shippingAddress()).isNull();
            assertThat(order.isFullyDigital()).isTrue();
        }

        @Test
        @DisplayName("I-9: un pedido mixto exige dirección y sigue el ciclo físico")
        void mixedRequiresAddressAndIsPhysical() {
            var order = OrderFixture.pendingMixedOrder();
            assertThat(order.shippingAddress()).isNotNull();
            assertThat(order.isFullyDigital()).isFalse();
            assertThat(order.hasPhysicalLines()).isTrue();
            assertThat(order.physicalLines()).hasSize(1);
        }

        @Test
        @DisplayName("I-2: las líneas se copian como snapshot inmutable")
        void linesAreImmutableSnapshot() {
            var order = OrderFixture.pendingPhysicalOrder();
            assertThatThrownBy(() -> order.lines().add(digitalLine()))
                    .isInstanceOf(UnsupportedOperationException.class);
        }
    }

    @Nested
    @DisplayName("Totales y desglose de IVA (I-3, A-2)")
    class TotalsAndTax {

        @Test
        @DisplayName("I-3: total = Σ (cantidad × precio unitario)")
        void totalIsSumOfLines() {
            // physicalLine: 2 × 49.99 = 99.98
            var order = OrderFixture.pendingPhysicalOrder();
            assertThat(order.total().amount()).isEqualByComparingTo("99.98");
            assertThat(order.total().currency()).isEqualTo("EUR");
        }

        @Test
        @DisplayName("I-3/A-2: el IVA se calcula hacia atrás desde el PVP (base = importe / 1.21)")
        void taxCalculatedBackwardsFromGross() {
            // gross = 99.98 al 21 % → base = 99.98 / 1.21 = 82.63 (HALF_UP), cuota = 17.35
            var order = OrderFixture.pendingPhysicalOrder();
            assertThat(order.taxBreakdown().lines()).hasSize(1);
            var taxLine = order.taxBreakdown().lines().getFirst();
            assertThat(taxLine.ratePct()).isEqualByComparingTo("21");
            assertThat(taxLine.base().amount()).isEqualByComparingTo("82.63");
            assertThat(taxLine.tax().amount()).isEqualByComparingTo("17.35");
            assertThat(order.taxTotal().amount()).isEqualByComparingTo("17.35");
        }

        @Test
        @DisplayName("I-3: base + cuota = total bruto (invariante de reparto de IVA)")
        void baseePlusTaxEqualsGross() {
            var order = OrderFixture.pendingMixedOrder();
            var breakdown = order.taxBreakdown();
            var reconstructed = breakdown.lines().stream()
                    .map(l -> l.base().plus(l.tax()))
                    .reduce(OrderFixture.eur("0.00"), (a, b) -> a.plus(b));
            assertThat(reconstructed.amount()).isEqualByComparingTo(order.total().amount());
        }

        @Test
        @DisplayName("I-3: líneas con el mismo % de IVA se agrupan en una sola línea de desglose")
        void sameRateLinesAreGrouped() {
            // physical (21%) + digital (21%) → un único grupo
            var order = OrderFixture.pendingMixedOrder();
            assertThat(order.taxBreakdown().lines()).hasSize(1);
        }
    }

    @Nested
    @DisplayName("markPaid — pago autorizado (UC-07, I-10)")
    class MarkPaid {

        @Test
        @DisplayName("PENDING_PAYMENT → PAID emite OrderPaid")
        void physicalGoesToPaidAndEmitsEvent() {
            var order = OrderFixture.pendingPhysicalOrder();
            order.markPaid(NOW.plusSeconds(60));

            assertThat(order.status()).isInstanceOf(OrderStatus.Paid.class);
            assertThat(order.pullDomainEvents())
                    .hasSize(1).first().isInstanceOf(OrderPaid.class);
        }

        @Test
        @DisplayName("A-7: un pedido 100 % digital pasa PAID → DELIVERED directo pero igual emite OrderPaid")
        void digitalGoesStraightToDelivered() {
            var order = OrderFixture.pendingDigitalOrder();
            order.markPaid(NOW.plusSeconds(60));

            assertThat(order.status()).isInstanceOf(OrderStatus.Delivered.class);
            // A-7: las líneas digitales se entregan vía OrderPaid, así que el evento SÍ se emite
            assertThat(order.pullDomainEvents())
                    .hasSize(1).first().isInstanceOf(OrderPaid.class);
        }

        @Test
        @DisplayName("A-7: un pedido mixto pasa a PAID (no a DELIVERED directo)")
        void mixedStaysPaid() {
            var order = OrderFixture.pendingMixedOrder();
            order.markPaid(NOW.plusSeconds(60));
            assertThat(order.status()).isInstanceOf(OrderStatus.Paid.class);
        }

        @Test
        @DisplayName("I-5: doble markPaid se rechaza (PAID ya no es PENDING_PAYMENT)")
        void doubleMarkPaidRejected() {
            var order = OrderFixture.pendingPhysicalOrder();
            order.markPaid(NOW.plusSeconds(60));

            assertThatThrownBy(() -> order.markPaid(NOW.plusSeconds(120)))
                    .isInstanceOf(InvalidOrderStateException.class);
        }

        @Test
        @DisplayName("el snapshot de líneas viaja completo en OrderPaid (event-carried state transfer)")
        void orderPaidCarriesLineSnapshot() {
            var order = OrderFixture.pendingDigitalOrder();
            order.markPaid(NOW.plusSeconds(60));
            var event = (OrderPaid) order.pullDomainEvents().getFirst();

            assertThat(event.lines()).hasSize(1);
            var line = event.lines().getFirst();
            assertThat(line.digitalAssetRef()).isNotBlank();
            assertThat(event.userId()).isEqualTo(USER_ID);
            assertThat(event.total().amount()).isEqualByComparingTo("19.99");
        }
    }

    @Nested
    @DisplayName("markPaymentFailed — rechazo definitivo (UC-07 2b)")
    class MarkPaymentFailed {

        @Test
        @DisplayName("PENDING_PAYMENT → PAYMENT_FAILED (terminal, sin evento saliente)")
        void goesToPaymentFailed() {
            var order = OrderFixture.pendingPhysicalOrder();
            order.markPaymentFailed(NOW.plusSeconds(60));

            assertThat(order.status()).isInstanceOf(OrderStatus.PaymentFailed.class);
            assertThat(order.pullDomainEvents()).isEmpty();
        }

        @Test
        @DisplayName("I-5: no se puede fallar un pedido ya pagado")
        void cannotFailPaidOrder() {
            var order = OrderFixture.paidPhysicalOrder();
            assertThatThrownBy(() -> order.markPaymentFailed(NOW.plusSeconds(120)))
                    .isInstanceOf(InvalidOrderStateException.class);
        }
    }

    @Nested
    @DisplayName("expire — expiración por timer (UC-08)")
    class Expire {

        @Test
        @DisplayName("solo expira si expires_at está vencido; emite OrderExpired")
        void expiresWhenDue() {
            var order = OrderFixture.pendingPhysicalOrder();
            var afterWindow = NOW.plus(PAYMENT_WINDOW).plusSeconds(1);
            order.expire(afterWindow);

            assertThat(order.status()).isInstanceOf(OrderStatus.Expired.class);
            assertThat(order.pullDomainEvents())
                    .hasSize(1).first().isInstanceOf(OrderExpired.class);
        }

        @Test
        @DisplayName("expira justo en el instante de vencimiento (borde: expiresAt no es 'antes')")
        void expiresExactlyAtBoundary() {
            var order = OrderFixture.pendingPhysicalOrder();
            order.expire(NOW.plus(PAYMENT_WINDOW));
            assertThat(order.status()).isInstanceOf(OrderStatus.Expired.class);
        }

        @Test
        @DisplayName("no expira antes de vencer")
        void doesNotExpireBeforeDue() {
            var order = OrderFixture.pendingPhysicalOrder();
            assertThatThrownBy(() -> order.expire(NOW.plusSeconds(60)))
                    .isInstanceOf(InvalidOrderStateException.class);
        }

        @Test
        @DisplayName("I-5: un pedido pagado no expira (el pedido nunca resucita, I-13)")
        void paidOrderDoesNotExpire() {
            var order = OrderFixture.paidPhysicalOrder();
            assertThatThrownBy(() -> order.expire(NOW.plus(Duration.ofDays(1))))
                    .isInstanceOf(InvalidOrderStateException.class);
        }
    }

    @Nested
    @DisplayName("Transiciones de gestor markShipped / markDelivered")
    class AdminTransitions {

        @Test
        @DisplayName("PAID → SHIPPED → DELIVERED es el camino físico válido")
        void physicalHappyPath() {
            var order = OrderFixture.paidPhysicalOrder();
            order.markShipped(NOW.plusSeconds(120));
            assertThat(order.status()).isInstanceOf(OrderStatus.Shipped.class);

            order.markDelivered(NOW.plusSeconds(180));
            assertThat(order.status()).isInstanceOf(OrderStatus.Delivered.class);
        }

        @Test
        @DisplayName("markShipped emite OrderShipped (fase 5: push web)")
        void markShippedEmitsOrderShipped() {
            var order = OrderFixture.paidPhysicalOrder();
            var now = NOW.plusSeconds(120);

            order.markShipped(now);

            var events = order.pullDomainEvents();
            assertThat(events).hasSize(1);
            var event = (OrderShipped) events.getFirst();
            assertThat(event.orderId()).isEqualTo(order.id());
            assertThat(event.userId()).isEqualTo(order.userId());
            assertThat(event.shippedAt()).isEqualTo(now);
        }

        @Test
        @DisplayName("markDelivered emite OrderDelivered (fase 5: push web)")
        void markDeliveredEmitsOrderDelivered() {
            var order = OrderFixture.paidPhysicalOrder();
            order.markShipped(NOW.plusSeconds(120));
            order.pullDomainEvents(); // descartar el OrderShipped
            var now = NOW.plusSeconds(180);

            order.markDelivered(now);

            var events = order.pullDomainEvents();
            assertThat(events).hasSize(1);
            var event = (OrderDelivered) events.getFirst();
            assertThat(event.orderId()).isEqualTo(order.id());
            assertThat(event.userId()).isEqualTo(order.userId());
            assertThat(event.deliveredAt()).isEqualTo(now);
        }

        @Test
        @DisplayName("I-5: no se puede enviar un pedido que aún no está pagado")
        void cannotShipPendingOrder() {
            var order = OrderFixture.pendingPhysicalOrder();
            assertThatThrownBy(() -> order.markShipped(NOW.plusSeconds(60)))
                    .isInstanceOf(InvalidOrderStateException.class);
        }

        @Test
        @DisplayName("I-5: no se puede entregar un pedido que no está enviado")
        void cannotDeliverUnshippedOrder() {
            var order = OrderFixture.paidPhysicalOrder();
            assertThatThrownBy(() -> order.markDelivered(NOW.plusSeconds(120)))
                    .isInstanceOf(InvalidOrderStateException.class);
        }
    }

    @Nested
    @DisplayName("pullDomainEvents — acumula y vacía (I-10)")
    class DomainEvents {

        @Test
        @DisplayName("un pedido recién creado no tiene eventos de dominio pendientes")
        void freshOrderHasNoEvents() {
            var order = OrderFixture.pendingPhysicalOrder();
            assertThat(order.pullDomainEvents()).isEmpty();
        }

        @Test
        @DisplayName("pullDomainEvents vacía la cola: un segundo pull no repite el evento")
        void pullDrainsTheQueue() {
            var order = OrderFixture.pendingPhysicalOrder();
            order.markPaid(NOW.plusSeconds(60));

            assertThat(order.pullDomainEvents()).hasSize(1);
            assertThat(order.pullDomainEvents()).isEmpty();
        }
    }

    @Nested
    @DisplayName("reconstitute — no re-valida transiciones")
    class Reconstitute {

        @Test
        @DisplayName("reconstruye un pedido en cualquier estado sin ejecutar la máquina de estados")
        void reconstitutesInAnyState() {
            var order = Order.reconstitute(OrderId.newId(), USER_ID,
                    List.of(new OrderLine(UUID.randomUUID(), "SKU", "Producto",
                            es.ugarrio.arqui.order.domain.shared.ProductType.PHYSICAL, 1,
                            OrderFixture.eur("10.00"), "IVA", new BigDecimal("21"), null)),
                    address(), "idem", NOW, null, new OrderStatus.Delivered(NOW.plusSeconds(200)), 7L);

            assertThat(order.status()).isInstanceOf(OrderStatus.Delivered.class);
            assertThat(order.isChargeable()).isFalse();
            assertThat(order.expiresAt()).isNull();
            assertThat(order.version()).isEqualTo(7L);
        }
    }
}
