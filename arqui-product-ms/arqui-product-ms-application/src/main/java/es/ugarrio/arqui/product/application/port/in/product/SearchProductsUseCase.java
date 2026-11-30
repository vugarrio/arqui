package es.ugarrio.arqui.product.application.port.in.product;

import es.ugarrio.arqui.product.application.common.PageResult;
import es.ugarrio.arqui.product.application.product.command.ProductSearchCriteria;
import es.ugarrio.arqui.product.domain.model.Product;

/** UC-06 (listado CMS): todos los estados, paginado, filtros básicos. Solo rol de gestión. */
public interface SearchProductsUseCase {
    PageResult<Product> execute(ProductSearchCriteria criteria);
}
