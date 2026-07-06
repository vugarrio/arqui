package com.arqui.product.application.port.in.product;

import com.arqui.product.domain.model.Product;
import com.arqui.product.domain.model.ProductId;

/** UC-03: BORRADOR → PUBLICADO. Emite ProductPublished (snapshot completo) vía outbox. */
public interface PublishProductUseCase {
    Product execute(ProductId productId);
}
