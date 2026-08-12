package es.ugarrio.arqui.product.application.product.command;

import es.ugarrio.arqui.product.domain.model.ProductType;

import java.math.BigDecimal;

/**
 * UC-01. Datos como primitivos: los VOs (Sku, Money…) los construye el use case —
 * la validación de invariantes es del dominio, no del transporte.
 * actorId es el sub del JWT validado (fase 6), resuelto en el controller.
 */
public record CreateProductCommand(
        String sku,
        String name,
        ProductType type,
        String description,
        String categoryId,
        String brandId,
        String taxRateId,
        String mainImageUrl,
        String digitalAssetRef,
        BigDecimal initialPriceAmount,
        String initialPriceCurrency,
        String actorId) {
}
