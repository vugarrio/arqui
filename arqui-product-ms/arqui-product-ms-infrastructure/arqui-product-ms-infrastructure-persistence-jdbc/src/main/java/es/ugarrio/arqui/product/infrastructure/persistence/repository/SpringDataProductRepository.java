package es.ugarrio.arqui.product.infrastructure.persistence.repository;

import es.ugarrio.arqui.product.infrastructure.persistence.entity.ProductEntity;
import org.springframework.data.repository.CrudRepository;

import java.util.Optional;
import java.util.UUID;

/**
 * Repositorio interno de Spring Data JDBC. NO es el port: el port {@code ProductRepository}
 * vive en application y lo implementa {@code JdbcProductRepository}, que delega aquí.
 */
public interface SpringDataProductRepository extends CrudRepository<ProductEntity, UUID> {

    Optional<ProductEntity> findBySku(String sku);

    boolean existsBySku(String sku);
}
