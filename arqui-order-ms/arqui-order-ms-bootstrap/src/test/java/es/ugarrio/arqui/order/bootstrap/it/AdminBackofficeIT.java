package es.ugarrio.arqui.order.bootstrap.it;

import es.ugarrio.arqui.order.application.checkout.command.CheckoutCommand;
import es.ugarrio.arqui.order.application.order.command.PaymentOutcomeCommand;
import es.ugarrio.arqui.order.application.port.in.checkout.CheckoutUseCase;
import es.ugarrio.arqui.order.application.port.in.order.DeliverOrderUseCase;
import es.ugarrio.arqui.order.application.port.in.order.GetOrderAdminUseCase;
import es.ugarrio.arqui.order.application.port.in.order.HandlePaymentOutcomeUseCase;
import es.ugarrio.arqui.order.application.port.in.order.ListOrdersAdminUseCase;
import es.ugarrio.arqui.order.application.port.in.order.ShipOrderUseCase;
import es.ugarrio.arqui.order.application.port.in.stock.GetStockLevelsUseCase;
import es.ugarrio.arqui.order.bootstrap.it.support.TestDataSeeder;
import es.ugarrio.arqui.order.domain.exception.InvalidOrderStateException;
import es.ugarrio.arqui.order.domain.exception.OrderNotFoundException;
import es.ugarrio.arqui.order.domain.order.Order;
import es.ugarrio.arqui.order.domain.shared.OrderId;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * IT del backoffice (fase 4): transiciones de gestor PAID → SHIPPED → DELIVERED, listado
 * cross-usuario con filtro/paginación en BD y consulta batch de stock — todo por los ports
 * reales bajo Postgres (Testcontainers), como el resto de la suite.
 *
 * <p>Cubre además el invariante I-10 (outbox en la misma transacción que el agregado) para
 * las transiciones de fase 5: OrderShipped y OrderDelivered. La cobertura de I-10 queda
 * repartida: {@link OutboxSameCommitIT} verifica OrderPaid (y el relay); este IT, los
 * eventos de ship/deliver.
 */
class AdminBackofficeIT extends AbstractIntegrationTest {

    @Autowired
    private CheckoutUseCase checkoutUseCase;
    @Autowired
    private HandlePaymentOutcomeUseCase handlePaymentOutcomeUseCase;
    @Autowired
    private ListOrdersAdminUseCase listOrdersAdminUseCase;
    @Autowired
    private GetOrderAdminUseCase getOrderAdminUseCase;
    @Autowired
    private ShipOrderUseCase shipOrderUseCase;
    @Autowired
    private DeliverOrderUseCase deliverOrderUseCase;
    @Autowired
    private GetStockLevelsUseCase getStockLevelsUseCase;
    @Autowired
    private TestDataSeeder seeder;
    @Autowired
    private JdbcTemplate jdbc;

    private static CheckoutCommand.ShippingAddressData address() {
        return new CheckoutCommand.ShippingAddressData("Ana", "Calle Mayor 1", null, "28013",
                "Madrid", "Madrid", "ES", "600123456");
    }

    /** Pedido físico en PENDING_PAYMENT por el camino real (checkout). */
    private Order createPendingPhysicalOrder(UUID userId) {
        var product = seeder.seedPhysicalProduct("SKU-ADM-" + userId, "50.00");
        seeder.seedStock(product, 20);
        seeder.seedCart(userId, product, 2);
        return checkoutUseCase.execute(new CheckoutCommand(userId, "idem-adm-" + userId, address()));
    }

    /** Pedido físico PAID: checkout + desenlace AUTHORIZED del banco. */
    private Order createPaidPhysicalOrder(UUID userId) {
        var order = createPendingPhysicalOrder(userId);
        handlePaymentOutcomeUseCase.execute(new PaymentOutcomeCommand(order.id(),
                PaymentOutcomeCommand.PaymentOutcome.AUTHORIZED));
        return order;
    }

    /** Filas del outbox del pedido con ese event_type (verificación del invariante I-10). */
    private Integer countOutboxRows(Order order, String eventType) {
        return jdbc.queryForObject(
                "SELECT count(*) FROM outbox WHERE aggregate_id = ? AND event_type = ?",
                Integer.class, order.id().value(), eventType);
    }

    @Test
    @DisplayName("Backoffice: PAID → ship → SHIPPED → deliver → DELIVERED (releído de BD)")
    void shipThenDeliverHappyPath() {
        var order = createPaidPhysicalOrder(UUID.randomUUID());

        shipOrderUseCase.execute(order.id());
        assertThat(getOrderAdminUseCase.execute(order.id()).status().label()).isEqualTo("SHIPPED");
        // I-10 (fase 5): la fila OrderShipped queda en el outbox en el mismo commit que la transición.
        assertThat(countOutboxRows(order, "OrderShipped")).isEqualTo(1);

        deliverOrderUseCase.execute(order.id());
        assertThat(getOrderAdminUseCase.execute(order.id()).status().label()).isEqualTo("DELIVERED");
        assertThat(countOutboxRows(order, "OrderDelivered")).isEqualTo(1);
    }

    @Test
    @DisplayName("Backoffice: ship sobre PENDING_PAYMENT es transición inválida")
    void shipRejectsNonPaidOrder() {
        var order = createPendingPhysicalOrder(UUID.randomUUID());

        assertThatThrownBy(() -> shipOrderUseCase.execute(order.id()))
                .isInstanceOf(InvalidOrderStateException.class);
        // Y no se movió nada: ni el estado ni el outbox (caso simétrico de I-10).
        assertThat(getOrderAdminUseCase.execute(order.id()).status().label()).isEqualTo("PENDING_PAYMENT");
        assertThat(countOutboxRows(order, "OrderShipped")).isZero();
    }

    @Test
    @DisplayName("Backoffice: un 100 % digital pagado ya está DELIVERED — ship es inválido")
    void shipRejectsDigitalDelivered() {
        var userId = UUID.randomUUID();
        var product = seeder.seedDigitalProduct("SKU-DIG-" + userId, "9.99");
        seeder.seedCart(userId, product, 1);
        var order = checkoutUseCase.execute(new CheckoutCommand(userId, "idem-dig-" + userId, null));
        handlePaymentOutcomeUseCase.execute(new PaymentOutcomeCommand(order.id(),
                PaymentOutcomeCommand.PaymentOutcome.AUTHORIZED));

        assertThat(getOrderAdminUseCase.execute(order.id()).status().label()).isEqualTo("DELIVERED");
        assertThatThrownBy(() -> shipOrderUseCase.execute(order.id()))
                .isInstanceOf(InvalidOrderStateException.class);
    }

    @Test
    @DisplayName("Backoffice: deliver exige SHIPPED (no salta desde PAID)")
    void deliverRequiresShippedFirst() {
        var order = createPaidPhysicalOrder(UUID.randomUUID());

        assertThatThrownBy(() -> deliverOrderUseCase.execute(order.id()))
                .isInstanceOf(InvalidOrderStateException.class);
    }

    @Test
    @DisplayName("Backoffice: detalle de pedido inexistente → OrderNotFoundException")
    void getOrderAdminNotFound() {
        assertThatThrownBy(() -> getOrderAdminUseCase.execute(OrderId.of(UUID.randomUUID())))
                .isInstanceOf(OrderNotFoundException.class);
    }

    @Test
    @DisplayName("Backoffice: listado cross-usuario con filtro por estado y paginación en BD")
    void listOrdersAdminFiltersByStatusAndPaginates() {
        var paid1 = createPaidPhysicalOrder(UUID.randomUUID());
        var paid2 = createPaidPhysicalOrder(UUID.randomUUID());
        var pending = createPendingPhysicalOrder(UUID.randomUUID());

        // Sin filtro: cross-usuario (otros tests siembran pedidos — se comprueba contención, no igualdad)
        var all = listOrdersAdminUseCase.execute(null, 0, 100);
        var allIds = all.content().stream().map(o -> o.id().value()).toList();
        assertThat(allIds).contains(paid1.id().value(), paid2.id().value(), pending.id().value());
        assertThat(all.totalElements()).isGreaterThanOrEqualTo(3);

        // Filtro por estado
        var paidPage = listOrdersAdminUseCase.execute("PAID", 0, 100);
        var paidIds = paidPage.content().stream().map(o -> o.id().value()).toList();
        assertThat(paidIds).contains(paid1.id().value(), paid2.id().value());
        assertThat(paidIds).doesNotContain(pending.id().value());
        assertThat(paidPage.content()).allMatch(o -> o.status().label().equals("PAID"));

        // Paginación en BD: página de 1 con total estable y orden más reciente primero
        var page0 = listOrdersAdminUseCase.execute("PAID", 0, 1);
        assertThat(page0.content()).hasSize(1);
        assertThat(page0.totalElements()).isEqualTo(paidPage.totalElements());
        var page1 = listOrdersAdminUseCase.execute("PAID", 1, 1);
        assertThat(page1.content()).hasSize(1);
        assertThat(page1.content().getFirst().id().value()).isNotEqualTo(page0.content().getFirst().id().value());
        assertThat(page0.content().getFirst().createdAt())
                .isAfterOrEqualTo(page1.content().getFirst().createdAt());
    }

    @Test
    @DisplayName("Backoffice: stock batch devuelve solo productos con ficha y descuenta reservas")
    void stockLevelsReturnsOnlyStockedProducts() {
        var userId = UUID.randomUUID();
        var physicalReserved = seeder.seedPhysicalProduct("SKU-STK-A-" + userId, "10.00");
        seeder.seedStock(physicalReserved, 10);
        var physicalFree = seeder.seedPhysicalProduct("SKU-STK-B-" + userId, "10.00");
        seeder.seedStock(physicalFree, 5);
        var digital = seeder.seedDigitalProduct("SKU-STK-D-" + userId, "3.00");

        // Una reserva activa (checkout sin pagar) debe descontar del disponible
        seeder.seedCart(userId, physicalReserved, 3);
        checkoutUseCase.execute(new CheckoutCommand(userId, "idem-stk-" + userId, address()));

        var levels = getStockLevelsUseCase.execute(List.of(physicalReserved, physicalFree, digital));

        assertThat(levels).hasSize(2); // el digital no tiene ficha de stock
        var reserved = levels.stream().filter(s -> s.productId().equals(physicalReserved)).findFirst().orElseThrow();
        assertThat(reserved.onHand()).isEqualTo(10);
        assertThat(reserved.available()).isEqualTo(7);
        var free = levels.stream().filter(s -> s.productId().equals(physicalFree)).findFirst().orElseThrow();
        assertThat(free.onHand()).isEqualTo(5);
        assertThat(free.available()).isEqualTo(5);
    }
}
