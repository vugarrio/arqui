package es.ugarrio.arqui.product.infrastructure.messaging.outbox;

import es.ugarrio.arqui.product.domain.event.PriceChanged;
import es.ugarrio.arqui.product.domain.event.ProductDiscontinued;
import es.ugarrio.arqui.product.domain.event.ProductEvent;
import es.ugarrio.arqui.product.domain.event.ProductPublished;
import es.ugarrio.arqui.product.domain.event.ProductSnapshot;
import es.ugarrio.arqui.product.domain.event.ProductUpdated;
import es.ugarrio.arqui.product.domain.model.Money;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import java.time.Instant;
import java.util.UUID;

/**
 * Serialización explícita evento de dominio → JSON (Jackson 3, tools.jackson).
 * A mano y no por reflexión: el JSON es el Published Language del contexto y su forma
 * es contrato (contracts/*.schema.json), no un accidente de los nombres de los records.
 *
 * El envelope técnico (eventId, schemaVersion…) lo añade {@link #envelope} al publicar;
 * el dominio no lo conoce (design.md §4.2). Versionado: cambios compatibles no suben
 * schemaVersion; los incompatibles lo suben y exigen consumidor tolerante a ambas.
 */
public final class ProductEventJsonMapper {

    private static final JsonMapper MAPPER = JsonMapper.builder().build();

    /** Fila lista para la outbox: tipo, versión de esquema y payload de negocio. */
    public record MappedEvent(String eventType, int schemaVersion, String payloadJson) {
    }

    private ProductEventJsonMapper() {
    }

    /** Switch exhaustivo (sealed): un evento nuevo sin mapeo rompe la compilación. */
    public static MappedEvent map(ProductEvent event) {
        return switch (event) {
            case ProductPublished e -> new MappedEvent("ProductPublished", 1, snapshotPayload(e.snapshot()));
            case ProductUpdated e -> new MappedEvent("ProductUpdated", 1, snapshotPayload(e.snapshot()));
            case PriceChanged e -> new MappedEvent("PriceChanged", 1, priceChangedPayload(e));
            case ProductDiscontinued e -> new MappedEvent("ProductDiscontinued", 1, discontinuedPayload(e));
        };
    }

    /** Envelope versionado del mensaje publicado en arqui.product.events (design.md §4.2). */
    public static String envelope(UUID eventId, String eventType, int schemaVersion,
                                  Instant occurredOn, UUID aggregateId, String payloadJson) {
        ObjectNode envelope = MAPPER.createObjectNode();
        envelope.put("eventId", eventId.toString());
        envelope.put("eventType", eventType);
        envelope.put("schemaVersion", schemaVersion);
        envelope.put("occurredOn", occurredOn.toString());
        envelope.put("aggregateId", aggregateId.toString());
        envelope.set("payload", MAPPER.readTree(payloadJson));
        return MAPPER.writeValueAsString(envelope);
    }

    // ------------------------------------------------------------------ payloads

    /** ProductPublished/ProductUpdated: snapshot completo (event-carried state transfer). */
    private static String snapshotPayload(ProductSnapshot snapshot) {
        ObjectNode node = MAPPER.createObjectNode();
        node.put("productId", snapshot.productId().value().toString());
        node.put("sku", snapshot.sku().value());
        node.put("name", snapshot.name());
        node.put("description", snapshot.description());
        node.put("type", snapshot.type().name());
        node.put("categoryId", snapshot.masterdataRefs().categoryId());
        node.put("brandId", snapshot.masterdataRefs().brandId());
        node.put("taxRateId", snapshot.masterdataRefs().taxRateId());
        node.set("price", money(snapshot.price()));
        node.put("mainImageUrl", snapshot.mainImageUrl());
        node.put("digitalAssetRef", snapshot.digitalAssetRef() == null ? null : snapshot.digitalAssetRef().value());
        node.put("publishedAt", snapshot.publishedAt().toString());
        return MAPPER.writeValueAsString(node);
    }

    private static String priceChangedPayload(PriceChanged event) {
        ObjectNode node = MAPPER.createObjectNode();
        node.put("productId", event.productId().value().toString());
        node.put("sku", event.sku().value());
        node.set("previousPrice", money(event.previousPrice()));
        node.set("newPrice", money(event.newPrice()));
        node.put("reason", event.reason());
        return MAPPER.writeValueAsString(node);
    }

    private static String discontinuedPayload(ProductDiscontinued event) {
        ObjectNode node = MAPPER.createObjectNode();
        node.put("productId", event.productId().value().toString());
        node.put("sku", event.sku().value());
        node.put("reason", event.reason());
        return MAPPER.writeValueAsString(node);
    }

    private static ObjectNode money(Money money) {
        ObjectNode node = MAPPER.createObjectNode();
        node.put("amount", money.amount());
        node.put("currency", money.currency());
        return node;
    }
}
