package es.ugarrio.arqui.order.bootstrap.it;

import es.ugarrio.arqui.order.application.checkout.command.CheckoutCommand;
import es.ugarrio.arqui.order.application.order.command.PaymentOutcomeCommand;
import es.ugarrio.arqui.order.application.order.result.PaymentOutcomeResult;
import es.ugarrio.arqui.order.application.port.in.checkout.CheckoutUseCase;
import es.ugarrio.arqui.order.application.port.in.order.ExpireOrderUseCase;
import es.ugarrio.arqui.order.application.port.in.order.HandlePaymentOutcomeUseCase;
import es.ugarrio.arqui.order.bootstrap.it.support.TestDataSeeder;
import es.ugarrio.arqui.order.domain.order.Order;
import es.ugarrio.arqui.order.domain.shared.OrderId;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * IT de idempotencia del aterrizaje del desenlace de pago (I-13, UC-07): la frontera
 * payment → order (HandlePaymentOutcomeUseCase). Reaplicar AUTHORIZED sobre un pedido ya
 * PAID es no-op (no doble confirmación de reserva, no doble OrderPaid). Y un AUTHORIZED
 * sobre un pedido EXPIRED responde ORDER_NOT_CHARGEABLE (payment ordenará el refund;
 * el pedido nunca resucita). Postgres real.
 */
class PaymentOutcomeIdempotencyIT extends AbstractIntegrationTest {

    @Autowired
    private CheckoutUseCase checkoutUseCase;
    @Autowired
    private HandlePaymentOutcomeUseCase handlePaymentOutcome;
    @Autowired
    private ExpireOrderUseCase expireOrderUseCase;
    @Autowired
    private TestDataSeeder seeder;
    @Autowired
    private JdbcTemplate jdbc;

    private static CheckoutCommand.ShippingAddressData address() {
        return new CheckoutCommand.ShippingAddressData("Ana", "Calle 1", null, "28013",
                "Madrid", "Madrid", "ES", "600123456");
    }

    private Order aPendingPhysicalOrder(UUID userId) {
        var product = seeder.seedPhysicalProduct("SKU-PO-" + userId, "40.00");
        seeder.seedStock(product, 10);
        seeder.seedCart(userId, product, 2);
        return checkoutUseCase.execute(new CheckoutCommand(userId, "idem-po-" + userId, address()));
    }

    @Test
    @DisplayName("I-13: reaplicar AUTHORIZED sobre un pedido ya PAID es no-op (sin doble evento ni doble VENTA)")
    void reapplyingAuthorizedIsNoOp() {
        var userId = UUID.randomUUID();
        var order = aPendingPhysicalOrder(userId);

        var first = handlePaymentOutcome.execute(new PaymentOutcomeCommand(
                order.id(), PaymentOutcomeCommand.PaymentOutcome.AUTHORIZED));
        var second = handlePaymentOutcome.execute(new PaymentOutcomeCommand(
                order.id(), PaymentOutcomeCommand.PaymentOutcome.AUTHORIZED));

        assertThat(first).isEqualTo(PaymentOutcomeResult.ORDER_PAID);
        assertThat(second).isEqualTo(PaymentOutcomeResult.ORDER_NOT_CHARGEABLE); // ya no cobrable

        // Un solo OrderPaid en la outbox y un solo movimiento VENTA (la reserva se confirmó una vez).
        Integer paidEvents = jdbc.queryForObject(
                "SELECT count(*) FROM outbox WHERE aggregate_id = ? AND event_type = 'OrderPaid'",
                Integer.class, order.id().value());
        assertThat(paidEvents).isEqualTo(1);

        // El token de tipo en BD es VENTA (el adapter traduce SALE del dominio, I-11).
        Integer sales = jdbc.queryForObject(
                "SELECT count(*) FROM stock_movement WHERE reference = ? AND type = 'VENTA'",
                Integer.class, order.id().value().toString());
        assertThat(sales).isEqualTo(1);
    }

    @Test
    @DisplayName("I-13: AUTHORIZED sobre un pedido EXPIRED responde ORDER_NOT_CHARGEABLE (el pedido no resucita)")
    void authorizedOnExpiredOrderIsNotChargeable() {
        var userId = UUID.randomUUID();
        var order = aPendingPhysicalOrder(userId);
        OrderId orderId = order.id();

        // Forzamos la expiración (verdad en Postgres) y la aplicamos.
        jdbc.update("UPDATE orders SET expires_at = now() - interval '1 minute' WHERE id = ?", orderId.value());
        assertThat(expireOrderUseCase.execute(orderId)).isTrue();

        var result = handlePaymentOutcome.execute(new PaymentOutcomeCommand(
                orderId, PaymentOutcomeCommand.PaymentOutcome.AUTHORIZED));

        assertThat(result).isEqualTo(PaymentOutcomeResult.ORDER_NOT_CHARGEABLE);
        String status = jdbc.queryForObject("SELECT status FROM orders WHERE id = ?", String.class, orderId.value());
        assertThat(status).isEqualTo("EXPIRED"); // nunca resucita (I-13)
    }

    @Test
    @DisplayName("rechazo definitivo lleva el pedido a PAYMENT_FAILED y libera la reserva")
    void definitiveRejectionFailsAndReleases() {
        var userId = UUID.randomUUID();
        var order = aPendingPhysicalOrder(userId);

        var result = handlePaymentOutcome.execute(new PaymentOutcomeCommand(
                order.id(), PaymentOutcomeCommand.PaymentOutcome.REJECTED_DEFINITIVE));

        assertThat(result).isEqualTo(PaymentOutcomeResult.ORDER_PAYMENT_FAILED);
        String status = jdbc.queryForObject("SELECT status FROM orders WHERE id = ?", String.class, order.id().value());
        assertThat(status).isEqualTo("PAYMENT_FAILED");
        Integer released = jdbc.queryForObject(
                "SELECT count(*) FROM stock_reservation WHERE order_id = ? AND status = 'RELEASED'",
                Integer.class, order.id().value());
        assertThat(released).isEqualTo(1);
    }
}
