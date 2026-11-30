package es.ugarrio.arqui.product.application.port.in.product;

import es.ugarrio.arqui.product.application.common.PageResult;
import es.ugarrio.arqui.product.application.product.command.PublishedProductSearchCriteria;
import es.ugarrio.arqui.product.domain.model.Product;

/** UC-07 (listado web pública): solo PUBLICADO por construcción (sin filtro de estado en la firma). */
public interface SearchPublishedProductsUseCase {
    PageResult<Product> execute(PublishedProductSearchCriteria criteria);
}
