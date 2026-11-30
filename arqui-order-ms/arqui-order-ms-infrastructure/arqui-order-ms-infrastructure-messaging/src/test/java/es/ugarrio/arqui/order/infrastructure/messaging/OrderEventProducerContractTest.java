package es.ugarrio.arqui.order.infrastructure.messaging;

import es.ugarrio.arqui.order.domain.order.Order;
import es.ugarrio.arqui.order.domain.order.OrderLine;
import es.ugarrio.arqui.order.domain.order.ShippingAddress;
import es.ugarrio.arqui.order.domain.order.event.OrderDelivered;
import es.ugarrio.arqui.order.domain.order.event.OrderEvent;
import es.ugarrio.arqui.order.domain.order.event.OrderExpired;
import es.ugarrio.arqui.order.domain.order.event.OrderPaid;
import es.ugarrio.arqui.order.domain.order.event.OrderShipped;
import es.ugarrio.arqui.order.domain.shared.Money;
import es.ugarrio.arqui.order.domain.shared.OrderId;
import es.ugarrio.arqui.order.domain.shared.ProductType;
import es.ugarrio.arqui.order.infrastructure.messaging.outbox.OrderEventJsonMapper;
import com.github.f4b6a3.uuid.UuidCreator;
import com.networknt.schema.Schema;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SpecificationVersion;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Contract test del PRODUCTOR (driver duro, diseño §8): cada OrderPaid/OrderExpired emitido
 * (envelope + payload, exactamente como lo construye el relay) valida contra su JSON Schema
 * de contracts/. Si el mapper y el schema divergen, esto rompe.
 */
class OrderEventProducerContractTest {

    private static final JsonMapper MAPPER = JsonMapper.builder().build();

    @Test
    void orderPaidSinCuponCumpleElSchemaV2() {
        // D-F4-1: desde fase 4 OrderPaid publica SIEMPRE v2; sin cupón, sin bloque discount.
        var event = eventOf(buildPaidOrder(), OrderPaid.class);
        assertMatchesSchema(event, "order-paid.v2.schema.json");
    }

    @Test
    void orderPaidConCuponCumpleElSchemaV2() {
        var event = eventOf(buildPaidOrderWithCoupon(), OrderPaid.class);
        assertMatchesSchema(event, "order-paid.v2.schema.json");
    }

    @Test
    void orderExpiredCumpleElSchemaV1() {
        var event = eventOf(buildExpiredOrder(), OrderExpired.class);
        assertMatchesSchema(event, "order-expired.v1.schema.json");
    }

    @Test
    void orderShippedCumpleElSchemaV1() {
        var event = eventOf(buildShippedOrder(), OrderShipped.class);
        assertMatchesSchema(event, "order-shipped.v1.schema.json");
    }

    @Test
    void orderDeliveredCumpleElSchemaV1() {
        var event = eventOf(buildDeliveredOrder(), OrderDelivered.class);
        assertMatchesSchema(event, "order-delivered.v1.schema.json");
    }

    @Test
    void elSchemaRechazaUnTipoAjeno() {
        // Control negativo: un OrderExpired NO valida contra el schema de OrderPaid.
        var event = eventOf(buildExpiredOrder(), OrderExpired.class);
        var errors = schema("order-paid.v2.schema.json").validate(toMessage(event));
        assertThat(errors).isNotEmpty();
    }

    @Test
    void elMensajeV2YaNoEsV1() {
        // v1 es historia publicada: lo que se emite hoy declara schemaVersion 2 y NO valida
        // contra v1 (const 1) — el consumer bilingüe de notification-ms enruta por versión.
        var event = eventOf(buildPaidOrder(), OrderPaid.class);
        var errors = schema("order-paid.v1.schema.json").validate(toMessage(event));
        assertThat(errors).isNotEmpty();
    }

    // ------------------------------------------------------------------ helpers

    private static JsonNode toMessage(OrderEvent event) {
        var mapped = OrderEventJsonMapper.map(event);
        var message = OrderEventJsonMapper.envelope(
                UuidCreator.getTimeOrderedEpoch(), mapped.eventType(), mapped.schemaVersion(),
                Instant.now(), aggregateId(event), mapped.payloadJson());
        return MAPPER.readTree(message);
    }

    private static void assertMatchesSchema(OrderEvent event, String schemaFile) {
        var errors = schema(schemaFile).validate(toMessage(event));
        assertThat(errors).withFailMessage("El mensaje no cumple %s: %s", schemaFile, errors).isEmpty();
    }

    private static Schema schema(String fileName) {
        // contracts/ vive en la raíz del micro; cwd = submódulo (infrastructure/infrastructure-messaging)
        var path = Path.of("..", "..", "contracts", fileName);
        try {
            return SchemaRegistry.withDefaultDialect(SpecificationVersion.DRAFT_2020_12)
                    .getSchema(Files.readString(path));
        } catch (IOException e) {
            throw new IllegalStateException("No se pudo leer el schema " + path.toAbsolutePath(), e);
        }
    }

    private static UUID aggregateId(OrderEvent event) {
        return switch (event) {
            case OrderPaid e -> e.orderId().value();
            case OrderExpired e -> e.orderId().value();
            case OrderShipped e -> e.orderId().value();
            case OrderDelivered e -> e.orderId().value();
        };
    }

    private static <T extends OrderEvent> T eventOf(Order order, Class<T> type) {
        return order.pullDomainEvents().stream()
                .filter(type::isInstance).map(type::cast).findFirst().orElseThrow();
    }

    private static Order buildPaidOrder() {
        var order = Order.checkout(OrderId.newId(), UUID.randomUUID(), List.of(physicalLine()),
                address(), "idem-key-1", Instant.now(), Duration.ofMinutes(15));
        order.markPaid(Instant.now());
        return order;
    }

    private static Order buildPaidOrderWithCoupon() {
        var discount = new es.ugarrio.arqui.order.domain.order.AppliedDiscount(
                "VERANO10", "PERCENT", new BigDecimal("10"), Money.of(new BigDecimal("2.42"), "EUR"));
        var order = Order.checkout(OrderId.newId(), UUID.randomUUID(), List.of(physicalLine()),
                address(), "idem-key-3", Instant.now(), Duration.ofMinutes(15), discount);
        order.markPaid(Instant.now());
        return order;
    }

    private static Order buildShippedOrder() {
        var order = buildPaidOrder();
        order.markShipped(Instant.now());
        return order;
    }

    private static Order buildDeliveredOrder() {
        var order = buildShippedOrder();
        order.markDelivered(Instant.now());
        return order;
    }

    private static Order buildExpiredOrder() {
        var order = Order.checkout(OrderId.newId(), UUID.randomUUID(), List.of(physicalLine()),
                address(), "idem-key-2", Instant.now().minus(Duration.ofMinutes(20)), Duration.ofMinutes(15));
        order.expire(Instant.now());
        return order;
    }

    private static OrderLine physicalLine() {
        return new OrderLine(UUID.randomUUID(), "SKU-001", "Teclado", ProductType.PHYSICAL, 2,
                Money.of(new BigDecimal("12.10"), "EUR"), "iva-general", new BigDecimal("21.00"), null);
    }

    private static ShippingAddress address() {
        return new ShippingAddress("Ada Lovelace", "Calle Mayor 1", null, "28001", "Madrid",
                "Madrid", "ES", "600000000");
    }
}
