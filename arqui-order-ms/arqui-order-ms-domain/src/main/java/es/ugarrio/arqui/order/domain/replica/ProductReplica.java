package es.ugarrio.arqui.order.domain.replica;

import es.ugarrio.arqui.order.domain.shared.Money;
import es.ugarrio.arqui.order.domain.shared.ProductType;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Read model, NO agregado: réplica local de producto/precio mantenida por el consumidor
 * de arqui.product.events (event-carried state transfer). taxRatePct viene resuelto por
 * el adapter (join con md_tax_rate). El checkout toma de aquí el snapshot de línea (I-2);
 * el carrito se proyecta contra esto en cada lectura (precio vivo, validación perezosa).
 */
public record ProductReplica(UUID productId, String sku, String name, ProductType type,
                             Money price, String taxRateId, BigDecimal taxRatePct,
                             String mainImageUrl, String digitalAssetRef, boolean purchasable) {
}
