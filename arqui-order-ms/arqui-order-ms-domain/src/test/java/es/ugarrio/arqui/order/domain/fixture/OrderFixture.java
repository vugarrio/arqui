package es.ugarrio.arqui.order.domain.fixture;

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
 * Fixtures de pedido: cada método deja el setup de un test en una línea. Sin framework,
 * solo el dominio puro. Los VOs usan valores realistas de la tienda (PVP con IVA incluido, A-2).
 */
public final class OrderFixture {

    public static final Instant NOW = Instant.parse("2026-07-08T10:00:00Z");
    public static final Duration PAYMENT_WINDOW = Duration.ofMinutes(15);
    public static final UUID USER_ID = UUID.fromString("00000000-0000-0000-0000-0000000000aa");

    private OrderFixture() {
    }

    public static Money eur(String amount) {
        return Money.of(new BigDecimal(amount), "EUR");
    }

    public static ShippingAddress address() {
        return new ShippingAddress("Ana García", "Calle Mayor 1", null, "28013",
                "Madrid", "Madrid", "ES", "600123456");
    }

    /** Línea física con IVA general 21 % (PVP con IVA incluido, A-2). */
    public static OrderLine physicalLine() {
        return new OrderLine(UUID.randomUUID(), "SKU-PHYS-1", "Teclado mecánico",
                ProductType.PHYSICAL, 2, eur("49.99"), "IVA_GENERAL",
                new BigDecimal("21"), null);
    }

    /** Línea digital con IVA general; exige digitalAssetRef, no lleva dirección. */
    public static OrderLine digitalLine() {
        return new OrderLine(UUID.randomUUID(), "SKU-DIG-1", "eBook Java 25",
                ProductType.DIGITAL, 1, eur("19.99"), "IVA_GENERAL",
                new BigDecimal("21"), "s3://assets/ebook-java-25.pdf");
    }

    /** Pedido físico en PENDING_PAYMENT (el estado inicial tras checkout). */
    public static Order pendingPhysicalOrder() {
        return Order.checkout(OrderId.newId(), USER_ID, List.of(physicalLine()),
                address(), "idem-key-phys", NOW, PAYMENT_WINDOW);
    }

    /** Pedido 100 % digital en PENDING_PAYMENT (sin dirección). */
    public static Order pendingDigitalOrder() {
        return Order.checkout(OrderId.newId(), USER_ID, List.of(digitalLine()),
                null, "idem-key-dig", NOW, PAYMENT_WINDOW);
    }

    /** Pedido mixto (físico + digital): exige dirección, sigue el ciclo físico (A-7). */
    public static Order pendingMixedOrder() {
        return Order.checkout(OrderId.newId(), USER_ID, List.of(physicalLine(), digitalLine()),
                address(), "idem-key-mixed", NOW, PAYMENT_WINDOW);
    }

    /** Pedido físico ya pagado (PAID), listo para markShipped. */
    public static Order paidPhysicalOrder() {
        var order = pendingPhysicalOrder();
        order.markPaid(NOW.plusSeconds(60));
        order.pullDomainEvents();
        return order;
    }
}
