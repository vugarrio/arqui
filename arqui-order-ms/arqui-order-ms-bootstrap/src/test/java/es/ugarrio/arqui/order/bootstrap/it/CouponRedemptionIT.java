package es.ugarrio.arqui.order.bootstrap.it;

import es.ugarrio.arqui.order.application.checkout.command.CheckoutCommand;
import es.ugarrio.arqui.order.application.order.command.PaymentOutcomeCommand;
import es.ugarrio.arqui.order.application.port.in.checkout.CheckoutUseCase;
import es.ugarrio.arqui.order.application.port.in.order.HandlePaymentOutcomeUseCase;
import es.ugarrio.arqui.order.application.port.in.promotion.CreateCouponUseCase;
import es.ugarrio.arqui.order.application.promotion.command.CreateCouponCommand;
import es.ugarrio.arqui.order.bootstrap.it.support.TestDataSeeder;
import es.ugarrio.arqui.order.domain.exception.CouponRejectedException;
import es.ugarrio.arqui.order.domain.order.Order;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * IT del módulo promotion (fase 4): el canje es una reserva (I-19/I-20/I-22) bajo Postgres
 * real — FOR UPDATE del cupón, COUNT bajo lock, índice único parcial, y resolución atómica
 * con la transición del pedido.
 */
class CouponRedemptionIT extends AbstractIntegrationTest {

    @Autowired
    private CheckoutUseCase checkoutUseCase;
    @Autowired
    private HandlePaymentOutcomeUseCase handlePaymentOutcomeUseCase;
    @Autowired
    private CreateCouponUseCase createCouponUseCase;
    @Autowired
    private TestDataSeeder seeder;
    @Autowired
    private JdbcTemplate jdbc;

    private static final UUID MANAGER = UUID.fromString("00000000-0000-0000-0000-0000000000bb");

    private static CheckoutCommand.ShippingAddressData address() {
        return new CheckoutCommand.ShippingAddressData("Ana", "Calle Mayor 1", null, "28013",
                "Madrid", "Madrid", "ES", "600123456");
    }

    private String createPercentCoupon(String code, int pct, Integer maxRedemptions) {
        return createCouponUseCase.execute(new CreateCouponCommand(code, "PERCENT",
                BigDecimal.valueOf(pct), null, Instant.now().minusSeconds(60),
                Instant.now().plusSeconds(3600), maxRedemptions, MANAGER)).code();
    }

    private String redemptionStatus(UUID orderId) {
        return jdbc.queryForObject(
                "SELECT status FROM promo_redemption WHERE order_id = ?", String.class, orderId);
    }

    /** Carrito de una línea física con stock y cupón anotado, listo para checkout. */
    private void seedCartWithCoupon(UUID userId, String price, String couponCode) {
        var product = seeder.seedPhysicalProduct("SKU-CPN-" + userId, price);
        seeder.seedStock(product, 50);
        seeder.seedCart(userId, product, 1);
        seeder.annotateCoupon(userId, couponCode);
    }

    @Test
    @DisplayName("UC-18: checkout con cupón deja total NETO, snapshot en orders y canje PENDING")
    void checkoutWithCouponRedeemsPending() {
        var userId = UUID.randomUUID();
        var code = createPercentCoupon("IT10-" + suffix(), 10, null);
        seedCartWithCoupon(userId, "100.00", code);

        Order order = checkoutUseCase.execute(new CheckoutCommand(userId, "idem-cpn-" + userId, address()));

        assertThat(order.total().amount()).isEqualByComparingTo("90.00");
        assertThat(order.grossTotal().amount()).isEqualByComparingTo("100.00");
        assertThat(order.discount().code()).isEqualTo(code);
        assertThat(redemptionStatus(order.id().value())).isEqualTo("PENDING");
        String persistedCode = jdbc.queryForObject(
                "SELECT discount_code FROM orders WHERE id = ?", String.class, order.id().value());
        assertThat(persistedCode).isEqualTo(code);
    }

    @Test
    @DisplayName("I-19: cupón agotado aborta el checkout ENTERO — ni pedido, ni reserva, ni canje")
    void exhaustedCouponRollsBackEverything() {
        var code = createPercentCoupon("IT1USE-" + suffix(), 10, 1);
        var winner = UUID.randomUUID();
        seedCartWithCoupon(winner, "50.00", code);
        checkoutUseCase.execute(new CheckoutCommand(winner, "idem-win-" + winner, address()));

        var loser = UUID.randomUUID();
        seedCartWithCoupon(loser, "50.00", code);

        assertThatThrownBy(() -> checkoutUseCase.execute(
                new CheckoutCommand(loser, "idem-lose-" + loser, address())))
                .isInstanceOf(CouponRejectedException.class)
                .satisfies(e -> assertThat(((CouponRejectedException) e).reasonCode())
                        .isEqualTo("EXHAUSTED"));

        Integer loserOrders = jdbc.queryForObject(
                "SELECT count(*) FROM orders WHERE user_id = ?", Integer.class, loser);
        Integer loserRedemptions = jdbc.queryForObject(
                "SELECT count(*) FROM promo_redemption WHERE user_id = ?", Integer.class, loser);
        assertThat(loserOrders).isZero();
        assertThat(loserRedemptions).isZero();
    }

    @Test
    @DisplayName("I-22: PAID confirma el canje; rechazo definitivo lo libera y el cliente recupera el cupón")
    void redemptionFollowsOrderOutcome() {
        var code = createPercentCoupon("ITRES-" + suffix(), 20, null);

        // Pedido que se paga → canje CONFIRMED
        var paidUser = UUID.randomUUID();
        seedCartWithCoupon(paidUser, "40.00", code);
        var paidOrder = checkoutUseCase.execute(new CheckoutCommand(paidUser, "idem-paid-" + paidUser, address()));
        handlePaymentOutcomeUseCase.execute(new PaymentOutcomeCommand(paidOrder.id(),
                PaymentOutcomeCommand.PaymentOutcome.AUTHORIZED));
        assertThat(redemptionStatus(paidOrder.id().value())).isEqualTo("CONFIRMED");

        // Pedido cuyo pago falla definitivo → canje RELEASED y el MISMO user puede reusar el cupón
        var failedUser = UUID.randomUUID();
        seedCartWithCoupon(failedUser, "40.00", code);
        var failedOrder = checkoutUseCase.execute(new CheckoutCommand(failedUser, "idem-fail-" + failedUser, address()));
        handlePaymentOutcomeUseCase.execute(new PaymentOutcomeCommand(failedOrder.id(),
                PaymentOutcomeCommand.PaymentOutcome.REJECTED_DEFINITIVE));
        assertThat(redemptionStatus(failedOrder.id().value())).isEqualTo("RELEASED");

        seedCartWithCoupon(failedUser, "40.00", code);
        var retryOrder = checkoutUseCase.execute(new CheckoutCommand(failedUser, "idem-retry-" + failedUser, address()));
        assertThat(redemptionStatus(retryOrder.id().value())).isEqualTo("PENDING");
    }

    @Test
    @DisplayName("I-20: el mismo cliente no canjea dos veces un cupón con canje activo (ALREADY_USED)")
    void sameUserCannotRedeemTwice() {
        var code = createPercentCoupon("ITDUP-" + suffix(), 10, null);
        var userId = UUID.randomUUID();
        seedCartWithCoupon(userId, "30.00", code);
        checkoutUseCase.execute(new CheckoutCommand(userId, "idem-first-" + userId, address()));

        seedCartWithCoupon(userId, "30.00", code);

        assertThatThrownBy(() -> checkoutUseCase.execute(
                new CheckoutCommand(userId, "idem-second-" + userId, address())))
                .isInstanceOf(CouponRejectedException.class)
                .satisfies(e -> assertThat(((CouponRejectedException) e).reasonCode())
                        .isEqualTo("ALREADY_USED"));
    }

    @Test
    @DisplayName("I-20 bajo concurrencia: 5 checkouts contra un cupón de 1 uso → exactamente 1 canje")
    void concurrentRedemptionsRespectLimit() throws InterruptedException {
        var code = createPercentCoupon("ITCONC-" + suffix(), 10, 1);
        int competitors = 5;
        var users = new UUID[competitors];
        for (int i = 0; i < competitors; i++) {
            users[i] = UUID.randomUUID();
            seedCartWithCoupon(users[i], "25.00", code);
        }

        var successes = new AtomicInteger();
        var rejections = new AtomicInteger();
        var start = new CountDownLatch(1);
        var done = new CountDownLatch(competitors);
        try (var pool = Executors.newFixedThreadPool(competitors)) {
            for (int i = 0; i < competitors; i++) {
                final UUID user = users[i];
                pool.submit(() -> {
                    try {
                        start.await();
                        checkoutUseCase.execute(new CheckoutCommand(user, "idem-conc-" + user, address()));
                        successes.incrementAndGet();
                    } catch (CouponRejectedException e) {
                        rejections.incrementAndGet();
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    } finally {
                        done.countDown();
                    }
                });
            }
            start.countDown();
            assertThat(done.await(60, TimeUnit.SECONDS)).isTrue();
        }

        assertThat(successes.get()).isEqualTo(1);
        assertThat(rejections.get()).isEqualTo(competitors - 1);
        Integer activeRedemptions = jdbc.queryForObject(
                "SELECT count(*) FROM promo_redemption r JOIN promo_coupon c ON c.id = r.coupon_id "
                        + "WHERE c.code = ? AND r.status <> 'RELEASED'", Integer.class, code);
        assertThat(activeRedemptions).isEqualTo(1);
    }

    private static String suffix() {
        return UUID.randomUUID().toString().substring(0, 8).toUpperCase();
    }
}
