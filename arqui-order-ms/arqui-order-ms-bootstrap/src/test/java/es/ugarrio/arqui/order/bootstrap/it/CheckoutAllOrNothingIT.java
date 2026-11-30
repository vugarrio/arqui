package es.ugarrio.arqui.order.bootstrap.it;

import es.ugarrio.arqui.order.application.checkout.command.CheckoutCommand;
import es.ugarrio.arqui.order.application.port.in.checkout.CheckoutUseCase;
import es.ugarrio.arqui.order.bootstrap.it.support.TestDataSeeder;
import es.ugarrio.arqui.order.domain.exception.InsufficientStockException;
import es.ugarrio.arqui.order.domain.order.Order;
import es.ugarrio.arqui.order.domain.order.OrderStatus;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.LinkedHashMap;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * IT del checkout (UC-05, I-6): la transacción central bajo Postgres real. Verifica el
 * comportamiento TODO-O-NADA: si una línea no tiene stock, ninguna reserva persiste
 * (rollback total), y la idempotencia por clave (I-14).
 */
class CheckoutAllOrNothingIT extends AbstractIntegrationTest {

    @Autowired
    private CheckoutUseCase checkoutUseCase;
    @Autowired
    private TestDataSeeder seeder;
    @Autowired
    private JdbcTemplate jdbc;

    private static CheckoutCommand.ShippingAddressData address() {
        return new CheckoutCommand.ShippingAddressData("Ana", "Calle Mayor 1", null, "28013",
                "Madrid", "Madrid", "ES", "600123456");
    }

    private int activeReservations(UUID orderId) {
        return jdbc.queryForObject(
                "SELECT count(*) FROM stock_reservation WHERE order_id = ? AND status = 'ACTIVE'",
                Integer.class, orderId);
    }

    @Test
    @DisplayName("checkout con stock suficiente crea el pedido en PENDING_PAYMENT y reserva todas las líneas")
    void happyPathReservesAllLines() {
        var userId = UUID.randomUUID();
        var p1 = seeder.seedPhysicalProduct("SKU-A-" + userId, "49.99");
        var p2 = seeder.seedPhysicalProduct("SKU-B-" + userId, "10.00");
        seeder.seedStock(p1, 10);
        seeder.seedStock(p2, 10);
        var cart = new LinkedHashMap<UUID, Integer>();
        cart.put(p1, 2);
        cart.put(p2, 3);
        seeder.seedCart(userId, cart);

        Order order = checkoutUseCase.execute(new CheckoutCommand(userId, "idem-ok-" + userId, address()));

        assertThat(order.status()).isInstanceOf(OrderStatus.PendingPayment.class);
        assertThat(activeReservations(order.id().value())).isEqualTo(2);
        // disponible bajó en ambos productos
        assertThat(jdbc.queryForObject("SELECT on_hand FROM stock_item WHERE product_id = ?", Integer.class, p1))
                .isEqualTo(10); // on_hand no baja al reservar (solo al confirmar)
    }

    @Test
    @DisplayName("I-6: si una línea no tiene stock, el checkout entero hace rollback (ninguna reserva persiste)")
    void insufficientStockRollsBackEverything() {
        var userId = UUID.randomUUID();
        var abundant = seeder.seedPhysicalProduct("SKU-ABND-" + userId, "20.00");
        var scarce = seeder.seedPhysicalProduct("SKU-SCRC-" + userId, "30.00");
        seeder.seedStock(abundant, 100);
        seeder.seedStock(scarce, 1);          // solo 1 disponible
        var cart = new LinkedHashMap<UUID, Integer>();
        cart.put(abundant, 5);
        cart.put(scarce, 3);                  // pide 3 de un producto con 1 → falla
        seeder.seedCart(userId, cart);

        assertThatThrownBy(() -> checkoutUseCase.execute(
                new CheckoutCommand(userId, "idem-fail-" + userId, address())))
                .isInstanceOf(InsufficientStockException.class);

        // TODO-O-NADA: ni siquiera la reserva del producto abundante quedó persistida.
        Integer reservationsForUser = jdbc.queryForObject(
                "SELECT count(*) FROM stock_reservation WHERE product_id IN (?, ?)",
                Integer.class, abundant, scarce);
        assertThat(reservationsForUser).isZero();
        // Y no se creó ningún pedido.
        Integer orders = jdbc.queryForObject(
                "SELECT count(*) FROM orders WHERE user_id = ?", Integer.class, userId);
        assertThat(orders).isZero();
    }

    @Test
    @DisplayName("I-14: reenviar el mismo checkout (misma clave) devuelve el MISMO pedido, no crea otro")
    void idempotentByKey() {
        var userId = UUID.randomUUID();
        var p1 = seeder.seedPhysicalProduct("SKU-IDEM-" + userId, "15.00");
        seeder.seedStock(p1, 10);
        seeder.seedCart(userId, p1, 1);

        var key = "idem-dup-" + userId;
        Order first = checkoutUseCase.execute(new CheckoutCommand(userId, key, address()));
        // El carrito se vació tras el primer checkout; el segundo debe devolver el mismo pedido
        // por la clave, SIN releer carrito ni crear otro.
        Order second = checkoutUseCase.execute(new CheckoutCommand(userId, key, address()));

        assertThat(second.id()).isEqualTo(first.id());
        Integer orders = jdbc.queryForObject(
                "SELECT count(*) FROM orders WHERE user_id = ?", Integer.class, userId);
        assertThat(orders).isEqualTo(1);
    }

    @Test
    @DisplayName("I-9: un pedido 100 % digital no reserva stock ni exige dirección")
    void digitalOrderDoesNotReserveStock() {
        var userId = UUID.randomUUID();
        var digital = seeder.seedDigitalProduct("SKU-DIG-" + userId, "9.99");
        seeder.seedCart(userId, digital, 1);

        Order order = checkoutUseCase.execute(new CheckoutCommand(userId, "idem-dig-" + userId, null));

        assertThat(order.status()).isInstanceOf(OrderStatus.PendingPayment.class);
        assertThat(activeReservations(order.id().value())).isZero();
        assertThat(order.shippingAddress()).isNull();
    }
}
