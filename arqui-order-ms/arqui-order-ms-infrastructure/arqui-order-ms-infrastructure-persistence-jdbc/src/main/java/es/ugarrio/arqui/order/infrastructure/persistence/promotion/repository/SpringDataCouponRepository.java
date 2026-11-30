package es.ugarrio.arqui.order.infrastructure.persistence.promotion.repository;

import es.ugarrio.arqui.order.infrastructure.persistence.promotion.entity.CouponEntity;
import org.springframework.data.repository.CrudRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Repositorio interno del cupón. El lock pesimista (D-F4-2) NO va aquí: el adapter lo
 * adquiere con SELECT ... FOR UPDATE y recarga después — mismo patrón que stock_item.
 */
public interface SpringDataCouponRepository extends CrudRepository<CouponEntity, UUID> {

    Optional<CouponEntity> findByCode(String code);

    boolean existsByCode(String code);

    List<CouponEntity> findAllByOrderByCreatedAtDesc();
}
