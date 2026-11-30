package es.ugarrio.arqui.order.application.fixture;

import es.ugarrio.arqui.order.domain.order.Order;
import es.ugarrio.arqui.order.domain.order.OrderLine;
import es.ugarrio.arqui.order.domain.order.ShippingAddress;
import es.ugarrio.arqui.order.domain.shared.Money;
import es.ugarrio.arqui.order.domain.shared.OrderId;
import es.ugarrio.arqui.order.domain.shared.ProductType;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Fixtures de pedido para los tests del módulo application. Réplica mínima del
 * OrderFixture de domain (no accesible aquí: domain no publica test-jar, a propósito).
 * Los pedidos se entregan con la cola de eventos drenada, como lo haría el repositorio.
 */
public final class OrderTestFixture {

    public static final Instant NOW = Instant.parse("2026-07-16T10:00:00Z");

    private OrderTestFixture() {
    }

    /** Pedido físico en PAID, listo para markShipped. */
    public static Order paidPhysicalOrder() {
        var line = new OrderLine(UUID.randomUUID(), "SKU-PHYS-1", "Teclado mecánico",
                ProductType.PHYSICAL, 2, Money.of(new BigDecimal("49.99"), "EUR"),
                "IVA_GENERAL", new BigDecimal("21"), null);
        var address = new ShippingAddress("Ana García", "Calle Mayor 1", null, "28013",
                "Madrid", "Madrid", "ES", "600123456");
        var order = Order.checkout(OrderId.newId(), UUID.randomUUID(), List.of(line),
                address, "idem-key", NOW.minusSeconds(600), Duration.ofMinutes(15));
        order.markPaid(NOW.minusSeconds(300));
        order.pullDomainEvents();
        return order;
    }

    /** Pedido físico en SHIPPED, listo para markDelivered. */
    public static Order shippedPhysicalOrder() {
        var order = paidPhysicalOrder();
        order.markShipped(NOW.minusSeconds(120));
        order.pullDomainEvents();
        return order;
    }
}
