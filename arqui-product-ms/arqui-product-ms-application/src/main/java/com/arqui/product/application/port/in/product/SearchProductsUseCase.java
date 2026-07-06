package com.arqui.product.application.port.in.product;

import com.arqui.product.application.common.PageResult;
import com.arqui.product.application.product.command.ProductSearchCriteria;
import com.arqui.product.domain.model.Product;

/** UC-06 (listado CMS): todos los estados, paginado, filtros básicos. Solo rol de gestión. */
public interface SearchProductsUseCase {
    PageResult<Product> execute(ProductSearchCriteria criteria);
}
