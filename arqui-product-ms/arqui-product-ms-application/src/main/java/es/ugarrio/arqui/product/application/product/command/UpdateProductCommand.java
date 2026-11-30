package es.ugarrio.arqui.product.application.product.command;

import es.ugarrio.arqui.product.domain.model.ProductId;

/** UC-02: edición de ficha. Ni precio, ni tipo, ni SKU — inmutables o con comando propio. */
public record UpdateProductCommand(
        ProductId productId,
        String name,
        String description,
        String mainImageUrl,
        String categoryId,
        String brandId,
        String taxRateId,
        String digitalAssetRef) {
}
