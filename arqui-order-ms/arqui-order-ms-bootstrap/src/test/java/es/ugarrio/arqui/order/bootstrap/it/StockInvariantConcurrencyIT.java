package es.ugarrio.arqui.order.bootstrap.it;

import es.ugarrio.arqui.order.application.checkout.command.CheckoutCommand;
import es.ugarrio.arqui.order.application.port.in.checkout.CheckoutUseCase;
import es.ugarrio.arqui.order.bootstrap.it.support.TestDataSeeder;
import es.ugarrio.arqui.order.domain.exception.InsufficientStockException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * IT de D-3: {@code disponible = on_hand − Σ reservas ACTIVE ≥ 0} (I-7) bajo concurrencia
 * REAL contra Postgres, no revisión de código. El lock pesimista (decisión 5,
 * {@code findByIdsLocking} con {@code FOR UPDATE}) es la garantía; un mock no sabe bloquear
 * filas, así que solo un IT con Testcontainers la ejercita de verdad.
 *
 * Dos invariantes distintos, dos tests: que nunca se sobrevenda (I-7 propiamente dicho) y
 * que el orden ascendente de {@code productId} al adquirir los locks —contrato del adapter,
 * ver {@code JdbcStockItemRepository}— evita el deadlock cuando dos checkouts cruzan los
 * mismos dos productos en orden inverso.
 */
class StockInvariantConcurrencyIT extends AbstractIntegrationTest {

    @Autowired
    private CheckoutUseCase checkoutUseCase;
    @Autowired
    private TestDataSeeder seeder;
    @Autowired
    private JdbcTemplate jdbc;

    private static CheckoutCommand.ShippingAddressData address() {
        return new CheckoutCommand.ShippingAddressData("Ana", "Calle 1", null, "28013",
                "Madrid", "Madrid", "ES", "600123456");
    }

    private int activeReservedQuantity(UUID productId) {
        return jdbc.queryForObject(
                "SELECT COALESCE(SUM(quantity), 0) FROM stock_reservation "
                        + "WHERE product_id = ? AND status = 'ACTIVE'",
                Integer.class, productId);
    }

    private int onHand(UUID productId) {
        return jdbc.queryForObject("SELECT on_hand FROM stock_item WHERE product_id = ?", Integer.class, productId);
    }

    @Test
    @DisplayName("I-7 bajo concurrencia: más demanda que stock nunca sobrevende, y los perdedores "
            + "reciben InsufficientStockException, no un error de lock")
    void concurrentCheckoutsNeverOversellStock() throws InterruptedException {
        int onHand = 5;
        int competitors = 8; // más demanda que disponible: el invariante debe recortar, no colapsar
        var product = seeder.seedPhysicalProduct("SKU-CONC-" + UUID.randomUUID(), "20.00");
        seeder.seedStock(product, onHand);

        var users = new UUID[competitors];
        for (int i = 0; i < competitors; i++) {
            users[i] = UUID.randomUUID();
            seeder.seedCart(users[i], product, 1);
        }

        var successes = new AtomicInteger();
        var insufficientStock = new AtomicInteger();
        List<Throwable> unexpected = Collections.synchronizedList(new ArrayList<>());
        var start = new CountDownLatch(1);
        var done = new CountDownLatch(competitors);
        try (var pool = Executors.newFixedThreadPool(competitors)) {
            for (UUID user : users) {
                pool.submit(() -> {
                    try {
                        start.await();
                        checkoutUseCase.execute(new CheckoutCommand(user, "idem-conc-" + user, address()));
                        successes.incrementAndGet();
                    } catch (InsufficientStockException e) {
                        insufficientStock.incrementAndGet();
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    } catch (Throwable t) {
                        unexpected.add(t);
                    } finally {
                        done.countDown();
                    }
                });
            }
            start.countDown();
            assertThat(done.await(60, TimeUnit.SECONDS)).isTrue();
        }

        // Ningún perdedor cae por un error de lock/timeout: el lock pesimista serializa,
        // no colisiona — quien pierde es porque ya no quedaba disponible, nunca por contención.
        assertThat(unexpected).isEmpty();
        assertThat(successes.get()).isEqualTo(onHand);
        assertThat(insufficientStock.get()).isEqualTo(competitors - onHand);

        // El invariante en Postgres, no en memoria: nunca se reservó más de lo que había.
        assertThat(activeReservedQuantity(product)).isEqualTo(onHand);
        // Reservar no toca on_hand (I-7): solo confirmar/vender lo hace.
        assertThat(onHand(product)).isEqualTo(onHand);
    }

    @Test
    @DisplayName("orden ascendente de productId evita el deadlock: checkouts concurrentes que "
            + "cruzan los mismos 2 productos en orden inverso completan todos, sin error de lock")
    void crossedProductOrderAcrossConcurrentCheckoutsNeverDeadlocks() throws InterruptedException {
        var productA = seeder.seedPhysicalProduct("SKU-DLK-A-" + UUID.randomUUID(), "10.00");
        var productB = seeder.seedPhysicalProduct("SKU-DLK-B-" + UUID.randomUUID(), "15.00");
        int perSide = 4;
        // Stock de sobra a propósito: este test no ejercita el recorte de I-7 (ese es el otro),
        // solo que cruzar el orden de los productos en el carrito no produce un deadlock real.
        // Demanda real por producto = perSide * 2 (los dos grupos compran de AMBOS productos,
        // solo cambia el orden dentro del carrito) — con margen para no rozar el invariante.
        int onHand = perSide * 2 + 2;
        seeder.seedStock(productA, onHand);
        seeder.seedStock(productB, onHand);

        var users = new UUID[perSide * 2];
        for (int i = 0; i < perSide; i++) {
            // Mitad de los carritos con A antes que B...
            var forwardUser = UUID.randomUUID();
            users[i] = forwardUser;
            var forwardLines = new LinkedHashMap<UUID, Integer>();
            forwardLines.put(productA, 1);
            forwardLines.put(productB, 1);
            seeder.seedCart(forwardUser, forwardLines);

            // ...la otra mitad con B antes que A: mismo par de productos, orden cruzado.
            var reverseUser = UUID.randomUUID();
            users[perSide + i] = reverseUser;
            var reverseLines = new LinkedHashMap<UUID, Integer>();
            reverseLines.put(productB, 1);
            reverseLines.put(productA, 1);
            seeder.seedCart(reverseUser, reverseLines);
        }

        var successes = new AtomicInteger();
        List<Throwable> unexpected = Collections.synchronizedList(new ArrayList<>());
        var start = new CountDownLatch(1);
        var done = new CountDownLatch(users.length);
        try (var pool = Executors.newFixedThreadPool(users.length)) {
            for (UUID user : users) {
                pool.submit(() -> {
                    try {
                        start.await();
                        checkoutUseCase.execute(new CheckoutCommand(user, "idem-dlk-" + user, address()));
                        successes.incrementAndGet();
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    } catch (Throwable t) {
                        unexpected.add(t);
                    } finally {
                        done.countDown();
                    }
                });
            }
            start.countDown();
            // Un deadlock real lo detecta Postgres (deadlock_timeout, 1 s por defecto) y lo
            // convierte en error mucho antes de este timeout; si algo cuelga hasta agotarlo,
            // es que el orden ascendente dejó de aplicarse.
            assertThat(done.await(60, TimeUnit.SECONDS)).isTrue();
        }

        assertThat(unexpected).isEmpty();
        assertThat(successes.get()).isEqualTo(users.length);
    }
}
