package es.ugarrio.arqui.order.infrastructure.messaging;

import es.ugarrio.arqui.order.application.replica.command.ProductEventData;
import es.ugarrio.arqui.order.infrastructure.messaging.consumer.ProductEventEnvelope;
import com.networknt.schema.Schema;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SpecificationVersion;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Contract test del CONSUMIDOR (primer par productor-consumidor real del monorepo, diseño §8):
 * un mensaje que valida contra el JSON Schema de arqui-product-ms/contracts/ DEBE parsearse
 * sin pérdida por {@link ProductEventEnvelope}. Si product-ms cambia el contrato de forma
 * incompatible, este test lo detecta antes que producción.
 */
class ProductEventConsumerContractTest {

    private static final JsonMapper MAPPER = JsonMapper.builder().build();
    // cwd = submódulo (infrastructure/infrastructure-messaging): 3 niveles hasta el monorepo
    private static final Path PRODUCT_CONTRACTS =
            Path.of("..", "..", "..", "arqui-product-ms", "contracts");

    private static final String PRODUCT_PUBLISHED = """
            {
              "eventId": "018f8f4e-0000-7000-8000-000000000001",
              "eventType": "ProductPublished",
              "schemaVersion": 1,
              "occurredOn": "2026-07-08T10:15:30Z",
              "aggregateId": "018f8f4e-0000-7000-8000-0000000000aa",
              "payload": {
                "productId": "018f8f4e-0000-7000-8000-0000000000aa",
                "sku": "TECLADO-001",
                "name": "Teclado mecánico",
                "description": "Teclado mecánico retroiluminado",
                "type": "PHYSICAL",
                "categoryId": "cat-001",
                "brandId": "brand-001",
                "taxRateId": "iva-general",
                "price": { "amount": 79.99, "currency": "EUR" },
                "mainImageUrl": "https://cdn.arqui.local/teclado.png",
                "digitalAssetRef": null,
                "publishedAt": "2026-07-08T10:15:30Z"
              }
            }
            """;

    @Test
    void mensajeValidoContraElContratoDeProductMsSeParseaSinPerdida() {
        // 1) El mensaje de ejemplo respeta el contrato del PRODUCTOR (product-ms).
        JsonNode message = MAPPER.readTree(PRODUCT_PUBLISHED);
        var errors = schema("product-published.v1.schema.json").validate(message);
        assertThat(errors).withFailMessage("El mensaje no cumple el contrato de product-ms: %s", errors).isEmpty();

        // 2) El consumidor lo mapea al comando del dominio sin perder datos clave.
        ProductEventData parsed = ProductEventEnvelope.parse(PRODUCT_PUBLISHED);
        assertThat(parsed).isInstanceOf(ProductEventData.ProductPublishedData.class);
        var published = (ProductEventData.ProductPublishedData) parsed;
        assertThat(published.snapshot().sku()).isEqualTo("TECLADO-001");
        assertThat(published.snapshot().priceAmount().doubleValue()).isEqualTo(79.99);
        assertThat(published.snapshot().priceCurrency()).isEqualTo("EUR");
        assertThat(published.snapshot().taxRateId()).isEqualTo("iva-general");
    }

    @Test
    void schemaVersionDesconocidaVaAlaDlqNoCrashea() {
        String futureVersion = PRODUCT_PUBLISHED.replace("\"schemaVersion\": 1", "\"schemaVersion\": 99");
        try {
            ProductEventEnvelope.parse(futureVersion);
            assertThat(false).withFailMessage("Debería lanzar UnsupportedEventException").isTrue();
        } catch (ProductEventEnvelope.UnsupportedEventException expected) {
            assertThat(expected.getMessage()).contains("schemaVersion");
        }
    }

    private static Schema schema(String fileName) {
        var path = PRODUCT_CONTRACTS.resolve(fileName);
        try {
            return SchemaRegistry.withDefaultDialect(SpecificationVersion.DRAFT_2020_12)
                    .getSchema(Files.readString(path));
        } catch (IOException e) {
            throw new IllegalStateException("No se pudo leer el schema " + path.toAbsolutePath(), e);
        }
    }
}
