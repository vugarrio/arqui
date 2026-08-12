package es.ugarrio.arqui.product.application.port.in.product;

import es.ugarrio.arqui.product.domain.model.Product;
import es.ugarrio.arqui.product.domain.model.ProductId;

/** UC-03: BORRADOR → PUBLICADO. Emite ProductPublished (snapshot completo) vía outbox. */
public interface PublishProductUseCase {
    Product execute(ProductId productId);
}
