package es.ugarrio.arqui.order.application.replica.command;

import es.ugarrio.arqui.order.domain.shared.ProductType;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Los 4 eventos de arqui.product.events v1 ya deserializados por el consumer (infra).
 * Sealed: el switch del caso de uso es exhaustivo — un tipo de evento nuevo en el
 * contrato rompe la compilación aquí, no en producción. Una schemaVersion desconocida
 * NO llega a esto: va a la DLQ desde el adapter (diseño §6).
 */
public sealed interface ProductEventData {

    UUID eventId();

    Instant occurredOn();

    /** Snapshot completo de la ficha (ProductPublished/ProductUpdated llevan la ficha entera). */
    record ProductSnapshotData(UUID productId, String sku, String name, ProductType type,
                               BigDecimal priceAmount, String priceCurrency, String taxRateId,
                               String mainImageUrl, String digitalAssetRef) {
    }

    record ProductPublishedData(UUID eventId, Instant occurredOn,
                                ProductSnapshotData snapshot) implements ProductEventData {
    }

    record ProductUpdatedData(UUID eventId, Instant occurredOn,
                              ProductSnapshotData snapshot) implements ProductEventData {
    }

    record PriceChangedData(UUID eventId, Instant occurredOn, UUID productId,
                            BigDecimal newAmount, String currency) implements ProductEventData {
    }

    record ProductDiscontinuedData(UUID eventId, Instant occurredOn,
                                   UUID productId) implements ProductEventData {
    }
}
