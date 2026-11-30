package es.ugarrio.arqui.order.infrastructure.persistence.replica.repository;

import es.ugarrio.arqui.order.infrastructure.persistence.replica.entity.ProductReplicaEntity;
import org.springframework.data.repository.CrudRepository;

import java.util.UUID;

/**
 * Repositorio interno del read model product_replica. Lo escribe SOLO el consumidor de
 * arqui.product.events (UC-11). Las lecturas con el tax_rate_pct resuelto (join a
 * md_tax_rate) las hace el adapter con SQL explícito, no aquí.
 */
public interface SpringDataProductReplicaRepository extends CrudRepository<ProductReplicaEntity, UUID> {
}
