package com.arqui.product.application.port.in.product;

import com.arqui.product.application.common.PageResult;
import com.arqui.product.application.product.command.PublishedProductSearchCriteria;
import com.arqui.product.domain.model.Product;

/** UC-07 (listado web pública): solo PUBLICADO por construcción (sin filtro de estado en la firma). */
public interface SearchPublishedProductsUseCase {
    PageResult<Product> execute(PublishedProductSearchCriteria criteria);
}
