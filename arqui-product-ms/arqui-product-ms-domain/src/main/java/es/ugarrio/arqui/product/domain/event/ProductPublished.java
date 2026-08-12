package es.ugarrio.arqui.product.domain.event;

import es.ugarrio.arqui.product.domain.model.ProductId;
import es.ugarrio.arqui.product.domain.model.Sku;

import java.time.Instant;

/**
 * Primera publicación del producto (UC-03): para el resto del sistema, aquí "nace"
 * algo comprable. order-ms crea su réplica local con el snapshot.
 */
public record ProductPublished(ProductSnapshot snapshot, Instant occurredOn) implements ProductEvent {

    @Override
    public ProductId productId() {
        return snapshot.productId();
    }

    @Override
    public Sku sku() {
        return snapshot.sku();
    }
}
