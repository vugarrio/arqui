package es.ugarrio.arqui.order.application.port.out.persistence;

import es.ugarrio.arqui.order.domain.replica.ProductReplica;
import es.ugarrio.arqui.order.domain.shared.Money;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Read model producto/precio. Lecturas: carrito y checkout (taxRatePct ya resuelto con
 * join a md_tax_rate). Escrituras: SOLO el consumidor de arqui.product.events (UC-11).
 */
public interface ProductReplicaRepository {

    Optional<ProductReplica> findById(UUID productId);

    List<ProductReplica> findByIds(Collection<UUID> productIds);

    /** ProductPublished/ProductUpdated: REEMPLAZA el snapshot entero (contrato de product-ms). */
    void upsert(ProductReplica replica, Instant lastEventAt);

    /** PriceChanged: jamás toca pedidos ni carritos (I-2). */
    void updatePrice(UUID productId, Money newPrice, Instant lastEventAt);

    /** ProductDiscontinued: purchasable = false, la fila se conserva (snapshots históricos). */
    void markDiscontinued(UUID productId, Instant lastEventAt);
}
