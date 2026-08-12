package es.ugarrio.arqui.product.domain.event;

import es.ugarrio.arqui.product.domain.model.ProductId;
import es.ugarrio.arqui.product.domain.model.Sku;

import java.time.Instant;

/** Descatalogación (UC-05, terminal). reason es opcional. order-ms marca la réplica como no comprable. */
public record ProductDiscontinued(
        ProductId productId,
        Sku sku,
        String reason,
        Instant occurredOn) implements ProductEvent {
}
