package es.ugarrio.arqui.order.bootstrap.it;

import es.ugarrio.arqui.order.application.port.in.replica.ApplyProductEventUseCase;
import es.ugarrio.arqui.order.application.replica.command.ProductEventData;
import es.ugarrio.arqui.order.domain.shared.ProductType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * IT de idempotencia del consumidor de arqui.product.events (I-17, UC-11): reaplicar el
 * mismo eventId no duplica la réplica ni el StockItem (processed_events como guardia, en la
 * misma transacción que la mutación). Postgres real.
 *
 * La tolerancia de versión (schemaVersion desconocida → DLQ sin crash) ya la cubre el
 * contract test del consumer a nivel de deserialización; aquí se prueba el efecto sobre la BD.
 */
class ProductEventConsumerIdempotencyIT extends AbstractIntegrationTest {

    @Autowired
    private ApplyProductEventUseCase applyProductEvent;
    @Autowired
    private JdbcTemplate jdbc;

    private static ProductEventData.ProductPublishedData published(UUID eventId, UUID productId,
                                                                   String sku, ProductType type) {
        var snapshot = new ProductEventData.ProductSnapshotData(productId, sku, "Producto " + sku, type,
                new BigDecimal("79.99"), "EUR", "iva-general",
                "https://cdn/img.png", type == ProductType.DIGITAL ? "s3://asset" : null);
        return new ProductEventData.ProductPublishedData(eventId, Instant.now(), snapshot);
    }

    @Test
    @DisplayName("I-17: reenviar el mismo eventId no duplica la réplica ni crea un segundo StockItem")
    void reapplyingSameEventIsNoOp() {
        var eventId = UUID.randomUUID();
        var productId = UUID.randomUUID();
        var event = published(eventId, productId, "SKU-IDEMP", ProductType.PHYSICAL);

        applyProductEvent.execute(event);
        applyProductEvent.execute(event); // reemisión con el MISMO eventId

        Integer replicas = jdbc.queryForObject(
                "SELECT count(*) FROM product_replica WHERE product_id = ?", Integer.class, productId);
        assertThat(replicas).isEqualTo(1);

        Integer stockItems = jdbc.queryForObject(
                "SELECT count(*) FROM stock_item WHERE product_id = ?", Integer.class, productId);
        assertThat(stockItems).isEqualTo(1); // A-9: físico nace con StockItem a 0, una sola vez

        Integer processed = jdbc.queryForObject(
                "SELECT count(*) FROM processed_events WHERE event_id = ?", Integer.class, eventId);
        assertThat(processed).isEqualTo(1);
    }

    @Test
    @DisplayName("A-9: al publicarse un producto físico nace su StockItem a 0 (existe, no comprable)")
    void physicalProductCreatesStockItemAtZero() {
        var productId = UUID.randomUUID();
        applyProductEvent.execute(published(UUID.randomUUID(), productId, "SKU-PHYS", ProductType.PHYSICAL));

        Integer onHand = jdbc.queryForObject(
                "SELECT on_hand FROM stock_item WHERE product_id = ?", Integer.class, productId);
        assertThat(onHand).isZero();
    }

    @Test
    @DisplayName("un producto digital NO genera StockItem (disponibilidad infinita)")
    void digitalProductHasNoStockItem() {
        var productId = UUID.randomUUID();
        applyProductEvent.execute(published(UUID.randomUUID(), productId, "SKU-DIG", ProductType.DIGITAL));

        Integer stockItems = jdbc.queryForObject(
                "SELECT count(*) FROM stock_item WHERE product_id = ?", Integer.class, productId);
        assertThat(stockItems).isZero();
    }
}
