package es.ugarrio.arqui.product.infrastructure.messaging.outbox;

import es.ugarrio.arqui.product.domain.event.PriceChanged;
import es.ugarrio.arqui.product.domain.event.ProductDiscontinued;
import es.ugarrio.arqui.product.domain.event.ProductEvent;
import es.ugarrio.arqui.product.domain.event.ProductPublished;
import es.ugarrio.arqui.product.domain.event.ProductSnapshot;
import es.ugarrio.arqui.product.domain.event.ProductUpdated;
import es.ugarrio.arqui.product.domain.model.DigitalAssetRef;
import es.ugarrio.arqui.product.domain.model.MasterdataRefs;
import es.ugarrio.arqui.product.domain.model.Money;
import es.ugarrio.arqui.product.domain.model.ProductId;
import es.ugarrio.arqui.product.domain.model.ProductType;
import es.ugarrio.arqui.product.domain.model.Sku;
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
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Contract test del PRODUCTOR (design.md §3.3-4): cada mensaje emitido (envelope + payload,
 * exactamente como lo construye el relay) valida contra su JSON Schema de contracts/.
 * El contrato es ejecutable, no un doc: si el mapper y el schema divergen, esto rompe.
 * Pact consumidor-productor llegará con order-ms (fase 2).
 */
class ProductEventContractTest {

    private static final JsonMapper MAPPER = JsonMapper.builder().build();
    private static final Instant OCCURRED_ON = Instant.parse("2026-07-06T10:00:00Z");

    private static final ProductId PRODUCT_ID = ProductId.newId();
    private static final Sku SKU = Sku.of("TECL-MEC-001");

    @Test
    void productPublishedMessageMatchesItsV1Schema() {
        var event = new ProductPublished(digitalSnapshot(), OCCURRED_ON);
        assertMatchesSchema(event, "product-published.v1.schema.json");
    }

    @Test
    void productPublishedWithoutDigitalAssetMatchesItsV1Schema() {
        var event = new ProductPublished(physicalSnapshot(), OCCURRED_ON);
        assertMatchesSchema(event, "product-published.v1.schema.json");
    }

    @Test
    void productUpdatedMessageMatchesItsV1Schema() {
        var event = new ProductUpdated(digitalSnapshot(), OCCURRED_ON);
        assertMatchesSchema(event, "product-updated.v1.schema.json");
    }

    @Test
    void priceChangedMessageMatchesItsV1Schema() {
        var event = new PriceChanged(PRODUCT_ID, SKU,
                Money.of(new BigDecimal("89.99"), "EUR"),
                Money.of(new BigDecimal("79.99"), "EUR"),
                "Rebajas de verano", OCCURRED_ON);
        assertMatchesSchema(event, "price-changed.v1.schema.json");
    }

    @Test
    void productDiscontinuedMessageMatchesItsV1SchemaEvenWithoutReason() {
        assertMatchesSchema(new ProductDiscontinued(PRODUCT_ID, SKU, "Fin de vida", OCCURRED_ON),
                "product-discontinued.v1.schema.json");
        // reason es opcional (UC-05): el contrato admite null
        assertMatchesSchema(new ProductDiscontinued(PRODUCT_ID, SKU, null, OCCURRED_ON),
                "product-discontinued.v1.schema.json");
    }

    @Test
    void schemaRejectsAForeignEventType() {
        // Control negativo: el test muerde. Un PriceChanged NO valida contra el schema de Published.
        var event = new PriceChanged(PRODUCT_ID, SKU,
                Money.of(new BigDecimal("89.99"), "EUR"),
                Money.of(new BigDecimal("79.99"), "EUR"),
                "Rebajas", OCCURRED_ON);
        var errors = schema("product-published.v1.schema.json").validate(toMessage(event));
        assertThat(errors).isNotEmpty();
    }

    // ------------------------------------------------------------------ helpers

    /** Construye el mensaje EXACTAMENTE igual que el relay: map() + envelope(). */
    private static JsonNode toMessage(ProductEvent event) {
        var mapped = ProductEventJsonMapper.map(event);
        var message = ProductEventJsonMapper.envelope(
                UuidCreator.getTimeOrderedEpoch(),
                mapped.eventType(),
                mapped.schemaVersion(),
                event.occurredOn(),
                event.productId().value(),
                mapped.payloadJson());
        return MAPPER.readTree(message);
    }

    private static void assertMatchesSchema(ProductEvent event, String schemaFile) {
        var errors = schema(schemaFile).validate(toMessage(event));
        assertThat(errors)
                .withFailMessage("El mensaje no cumple %s: %s", schemaFile, errors)
                .isEmpty();
    }

    private static Schema schema(String fileName) {
        // contracts/ vive en la raíz del micro; los tests corren con cwd = submódulo
        // (infrastructure/infrastructure-messaging), dos niveles por debajo
        var path = Path.of("..", "..", "contracts", fileName);
        try {
            return SchemaRegistry.withDefaultDialect(SpecificationVersion.DRAFT_2020_12)
                    .getSchema(Files.readString(path));
        } catch (IOException e) {
            throw new IllegalStateException("No se pudo leer el schema " + path.toAbsolutePath(), e);
        }
    }

    private static ProductSnapshot digitalSnapshot() {
        return new ProductSnapshot(PRODUCT_ID, SKU, "Teclado mecánico 75%",
                "Teclado compacto con switches intercambiables",
                ProductType.DIGITAL, new MasterdataRefs("cat-001", "brand-042", "iva-general"),
                Money.of(new BigDecimal("89.99"), "EUR"), "https://cdn.arqui.local/img.jpg",
                new DigitalAssetRef("asset://downloads/manual.pdf"), OCCURRED_ON);
    }

    private static ProductSnapshot physicalSnapshot() {
        return new ProductSnapshot(PRODUCT_ID, SKU, "Teclado mecánico 75%",
                "Teclado compacto con switches intercambiables",
                ProductType.PHYSICAL, new MasterdataRefs("cat-001", "brand-042", "iva-general"),
                Money.of(new BigDecimal("89.99"), "EUR"), "https://cdn.arqui.local/img.jpg",
                null, OCCURRED_ON);
    }
}
