package es.ugarrio.arqui.product.application.port.in.product;

import es.ugarrio.arqui.product.domain.model.Product;
import es.ugarrio.arqui.product.domain.model.ProductId;

/** UC-06 (ficha CMS): cualquier estado. Solo rol de gestión de catálogo. */
public interface GetProductUseCase {
    Product execute(ProductId productId);
}
