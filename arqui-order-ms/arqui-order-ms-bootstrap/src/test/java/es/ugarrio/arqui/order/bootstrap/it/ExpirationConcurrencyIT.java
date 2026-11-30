package es.ugarrio.arqui.order.bootstrap.it;

import es.ugarrio.arqui.order.application.checkout.command.CheckoutCommand;
import es.ugarrio.arqui.order.application.port.in.checkout.CheckoutUseCase;
import es.ugarrio.arqui.order.application.port.in.order.ExpireOrderUseCase;
import es.ugarrio.arqui.order.bootstrap.it.support.TestDataSeeder;
import es.ugarrio.arqui.order.domain.order.Order;
import es.ugarrio.arqui.order.domain.shared.OrderId;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * IT de expiración multi-instancia (UC-08, decisión 1 del diseño): dos ExpireOrder
 * concurrentes sobre el MISMO pedido producen exactamente un EXPIRED. La red es el
 * optimistic locking (@Version) sobre orders + la idempotencia del caso de uso (si el
 * pedido ya no está PENDING_PAYMENT, no-op). Sin claim distribuido. Postgres real.
 */
class ExpirationConcurrencyIT extends AbstractIntegrationTest {

    @Autowired
    private CheckoutUseCase checkoutUseCase;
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

    /** Crea un pedido físico y fuerza su vencimiento moviendo expires_at al pasado (la verdad es Postgres). */
    private OrderId anExpiredOrder(UUID userId) {
        var product = seeder.seedPhysicalProduct("SKU-EXP-" + userId, "30.00");
        seeder.seedStock(product, 10);
        seeder.seedCart(userId, product, 2);
        Order order = checkoutUseCase.execute(new CheckoutCommand(userId, "idem-exp-" + userId, address()));
        jdbc.update("UPDATE orders SET expires_at = now() - interval '1 minute' WHERE id = ?", order.id().value());
        return order.id();
    }

    /**
     * Correcto tras el fix del optimistic locking: bajo dos ExpireOrder REALMENTE simultáneos,
     * EXACTAMENTE UNO gana. La versión de concurrencia (@Version) viaja con el agregado —la
     * leída en findById, no una releída en el save—, así que las dos transacciones parten de
     * la misma versión y solo una puede materializar el UPDATE; la otra choca con
     * OptimisticLockingFailureException y hace rollback (no publica nada). Resultado: un solo
     * EXPIRED, una sola reserva RELEASED y UNA sola fila OrderExpired en la outbox (sin
     * duplicado). La idempotencia de efecto sigue ahí como segunda red, pero ya no se depende
     * de ella para evitar la doble publicación.
     */
    @Test
    @DisplayName("dos ExpireOrder concurrentes: exactamente un ganador, un EXPIRED y un solo OrderExpired en outbox")
    void concurrentExpirationConvergesToSingleExpired() throws Exception {
        var userId = UUID.randomUUID();
        var orderId = anExpiredOrder(userId);

        // Dos "instancias del timer" ejecutando a la vez sobre el mismo pedido.
        ExecutorService pool = Executors.newFixedThreadPool(2);
        long winners;
        try {
            Callable<Boolean> expire = () -> {
                try {
                    return expireOrderUseCase.execute(orderId);
                } catch (RuntimeException e) {
                    // El perdedor de la carrera (OptimisticLockingFailureException) cuenta como "no expiró".
                    return false;
                }
            };
            List<Future<Boolean>> results = pool.invokeAll(List.of(expire, expire));
            winners = results.stream().filter(f -> {
                try {
                    return f.get();
                } catch (Exception e) {
                    return false;
                }
            }).count();
        } finally {
            pool.shutdownNow();
        }

        // El optimistic locking garantiza UN solo ganador: el otro hace rollback.
        assertThat(winners).isEqualTo(1L);

        // Estado final coherente.
        String status = jdbc.queryForObject("SELECT status FROM orders WHERE id = ?", String.class, orderId.value());
        assertThat(status).isEqualTo("EXPIRED");

        // La reserva quedó liberada (I-8), sin quedar ACTIVE.
        Integer released = jdbc.queryForObject(
                "SELECT count(*) FROM stock_reservation WHERE order_id = ? AND status = 'RELEASED'",
                Integer.class, orderId.value());
        assertThat(released).isEqualTo(1);
        Integer active = jdbc.queryForObject(
                "SELECT count(*) FROM stock_reservation WHERE order_id = ? AND status = 'ACTIVE'",
                Integer.class, orderId.value());
        assertThat(active).isZero();

        // Sin doble publicación: el perdedor hizo rollback → UNA sola fila OrderExpired.
        Integer outboxExpired = jdbc.queryForObject(
                "SELECT count(*) FROM outbox WHERE aggregate_id = ? AND event_type = 'OrderExpired'",
                Integer.class, orderId.value());
        assertThat(outboxExpired).isEqualTo(1);
    }

    @Test
    @DisplayName("expirar un pedido que ya no está PENDING_PAYMENT es no-op (devuelve false, no lanza)")
    void expiringNonPendingOrderIsNoOp() {
        var userId = UUID.randomUUID();
        var orderId = anExpiredOrder(userId);

        assertThat(expireOrderUseCase.execute(orderId)).isTrue();   // primera vez: expira
        assertThat(expireOrderUseCase.execute(orderId)).isFalse();  // ya EXPIRED: no-op
    }
}
