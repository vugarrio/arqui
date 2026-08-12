package es.ugarrio.arqui.product.domain.event;

import es.ugarrio.arqui.product.domain.model.ProductId;
import es.ugarrio.arqui.product.domain.model.Sku;

import java.time.Instant;

/** Edición de ficha de un producto PUBLICADO (UC-02). Mismo snapshot completo: reemplazo, no parche. */
public record ProductUpdated(ProductSnapshot snapshot, Instant occurredOn) implements ProductEvent {

    @Override
    public ProductId productId() {
        return snapshot.productId();
    }

    @Override
    public Sku sku() {
        return snapshot.sku();
    }
}
