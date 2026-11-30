package es.ugarrio.arqui.product.application.port.out.persistence;

import es.ugarrio.arqui.product.application.common.PageResult;
import es.ugarrio.arqui.product.application.product.command.ProductSearchCriteria;
import es.ugarrio.arqui.product.domain.model.Product;
import es.ugarrio.arqui.product.domain.model.ProductId;
import es.ugarrio.arqui.product.domain.model.Sku;

import java.util.Optional;

/** Port out de persistencia del agregado. Adapter: JpaProductRepository (infrastructure). */
public interface ProductRepository {

    Product save(Product product);

    Optional<Product> findById(ProductId id);

    Optional<Product> findBySku(Sku sku);

    boolean existsBySku(Sku sku);

    PageResult<Product> search(ProductSearchCriteria criteria);
}
