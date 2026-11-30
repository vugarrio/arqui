package es.ugarrio.arqui.product.domain.event;

import es.ugarrio.arqui.product.domain.model.DigitalAssetRef;
import es.ugarrio.arqui.product.domain.model.MasterdataRefs;
import es.ugarrio.arqui.product.domain.model.Money;
import es.ugarrio.arqui.product.domain.model.ProductId;
import es.ugarrio.arqui.product.domain.model.ProductType;
import es.ugarrio.arqui.product.domain.model.Sku;

import java.time.Instant;

/**
 * Snapshot completo de negocio para event-carried state transfer: el consumidor
 * reemplaza su réplica, no parchea. Solo ids de masterdata, nunca expandidos.
 * Lo construye el agregado; no valida (sus componentes ya son VOs válidos).
 */
public record ProductSnapshot(
        ProductId productId,
        Sku sku,
        String name,
        String description,
        ProductType type,
        MasterdataRefs masterdataRefs,
        Money price,
        String mainImageUrl,
        DigitalAssetRef digitalAssetRef,
        Instant publishedAt) {
}
