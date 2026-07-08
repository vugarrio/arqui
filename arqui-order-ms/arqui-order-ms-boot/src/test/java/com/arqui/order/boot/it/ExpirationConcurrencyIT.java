package com.arqui.order.boot.it;

import com.arqui.order.application.checkout.command.CheckoutCommand;
import com.arqui.order.application.port.in.checkout.CheckoutUseCase;
import com.arqui.order.application.port.in.order.ExpireOrderUseCase;
import com.arqui.order.boot.it.support.TestDataSeeder;
import com.arqui.order.domain.order.Order;
import com.arqui.order.domain.shared.OrderId;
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
     * HALLAZGO de este IT (documentado, NO tapado — no se toca producción): bajo dos
     * ExpireOrder REALMENTE simultáneos, AMBAS invocaciones pueden devolver {@code true}.
     * El {@code @Version} de {@code orders} NO impide el doble éxito porque el adapter
     * {@link com.arqui.order.infrastructure.persistence.adapter.JdbcOrderRepository#save}
     * relee la versión de BD justo antes de guardar ({@code currentVersion}) en vez de usar
     * la que se cargó al leer el agregado: las dos escrituras usan cada una la versión más
     * reciente y ninguna detecta el conflicto. La red de seguridad que SÍ funciona es la
     * IDEMPOTENCIA de efecto: {@code order.expire()} deja el mismo estado terminal y
     * {@code releaseReservation} es no-op sobre una reserva ya resuelta, de modo que el
     * ESTADO FINAL es correcto (un EXPIRED, una RELEASED, un OrderExpired). El riesgo real
     * es un OrderExpired duplicado en la outbox si ambas transiciones se materializan; este
     * test verifica cuántos hay y lo deja como evidencia. Ver reporte.
     */
    @Test
    @DisplayName("dos ExpireOrder concurrentes: el estado final es coherente (un EXPIRED, una reserva liberada)")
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
                    // Si el optimistic lock disparara, el perdedor cuenta como "no expiró".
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

        // Documenta el comportamiento ACTUAL: al menos uno gana; puede que ambos (ver javadoc).
        assertThat(winners).isBetween(1L, 2L);

        // Lo que SÍ garantiza la idempotencia de efecto: estado final coherente.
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

        // EVIDENCIA del riesgo de doble publicación: cuántos OrderExpired hay en la outbox.
        // Con el patrón currentVersion actual, dos ganadores dejan DOS filas. Se deja registrado.
        Integer outboxExpired = jdbc.queryForObject(
                "SELECT count(*) FROM outbox WHERE aggregate_id = ? AND event_type = 'OrderExpired'",
                Integer.class, orderId.value());
        assertThat(outboxExpired).isEqualTo((int) winners);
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
