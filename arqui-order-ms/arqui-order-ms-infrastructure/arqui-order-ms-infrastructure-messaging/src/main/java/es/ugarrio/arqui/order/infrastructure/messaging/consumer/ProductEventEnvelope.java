package es.ugarrio.arqui.order.infrastructure.messaging.consumer;

import es.ugarrio.arqui.order.application.replica.command.ProductEventData;
import es.ugarrio.arqui.order.domain.shared.ProductType;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Parser explícito del envelope versionado de arqui.product.events → {@link ProductEventData}
 * del dominio de application (Jackson 3, tools.jackson). A mano y no por binding automático:
 * el contrato es el Published Language de product-ms (arqui-product-ms/contracts/), no los
 * nombres de unos records.
 *
 * TOLERANCIA DE VERSIÓN (diseño §4.5): schemaVersion desconocida o eventType no reconocido
 * lanzan {@link UnsupportedEventException} — el consumer los manda a la DLQ sin romper la
 * réplica del resto del catálogo. Un payload malformado lanza otra excepción → misma DLQ.
 */
public final class ProductEventEnvelope {

    private static final JsonMapper MAPPER = JsonMapper.builder().build();
    private static final int SUPPORTED_VERSION = 1;

    private ProductEventEnvelope() {
    }

    /** Evento que este consumidor no sabe procesar (versión o tipo): va a la DLQ, no crashea. */
    public static final class UnsupportedEventException extends RuntimeException {
        public UnsupportedEventException(String message) {
            super(message);
        }
    }

    public static ProductEventData parse(String rawMessage) {
        JsonNode root = MAPPER.readTree(rawMessage);
        String eventType = text(root, "eventType");
        int schemaVersion = root.path("schemaVersion").asInt(-1);
        if (schemaVersion != SUPPORTED_VERSION) {
            throw new UnsupportedEventException(
                    "schemaVersion no soportada para " + eventType + ": " + schemaVersion);
        }
        UUID eventId = UUID.fromString(text(root, "eventId"));
        Instant occurredOn = Instant.parse(text(root, "occurredOn"));
        JsonNode payload = root.path("payload");

        return switch (eventType) {
            case "ProductPublished" -> new ProductEventData.ProductPublishedData(
                    eventId, occurredOn, snapshot(payload));
            case "ProductUpdated" -> new ProductEventData.ProductUpdatedData(
                    eventId, occurredOn, snapshot(payload));
            case "PriceChanged" -> new ProductEventData.PriceChangedData(
                    eventId, occurredOn,
                    UUID.fromString(text(payload, "productId")),
                    payload.path("newPrice").path("amount").decimalValue(),
                    text(payload.path("newPrice"), "currency"));
            case "ProductDiscontinued" -> new ProductEventData.ProductDiscontinuedData(
                    eventId, occurredOn, UUID.fromString(text(payload, "productId")));
            default -> throw new UnsupportedEventException("eventType desconocido: " + eventType);
        };
    }

    private static ProductEventData.ProductSnapshotData snapshot(JsonNode payload) {
        JsonNode price = payload.path("price");
        BigDecimal amount = price.path("amount").decimalValue();
        return new ProductEventData.ProductSnapshotData(
                UUID.fromString(text(payload, "productId")),
                text(payload, "sku"),
                text(payload, "name"),
                ProductType.valueOf(text(payload, "type")),
                amount,
                text(price, "currency"),
                text(payload, "taxRateId"),
                text(payload, "mainImageUrl"),
                payload.hasNonNull("digitalAssetRef") ? payload.get("digitalAssetRef").asString() : null);
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node.path(field);
        if (value.isMissingNode() || value.isNull()) {
            throw new IllegalArgumentException("Campo obligatorio ausente en el evento: " + field);
        }
        return value.asString();
    }
}
