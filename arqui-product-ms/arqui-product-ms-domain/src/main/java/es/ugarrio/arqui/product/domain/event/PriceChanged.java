package es.ugarrio.arqui.product.domain.event;

import es.ugarrio.arqui.product.domain.model.Money;
import es.ugarrio.arqui.product.domain.model.ProductId;
import es.ugarrio.arqui.product.domain.model.Sku;

import java.time.Instant;

/**
 * Cambio de precio de un producto PUBLICADO (UC-04). Evento de primera clase, no un
 * ProductUpdated más: sus consumidores no deben hacer diff de snapshots.
 * order-ms actualiza su réplica — JAMÁS repricea pedidos (el precio de línea es snapshot).
 */
public record PriceChanged(
        ProductId productId,
        Sku sku,
        Money previousPrice,
        Money newPrice,
        String reason,
        Instant occurredOn) implements ProductEvent {
}
