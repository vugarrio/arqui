package es.ugarrio.arqui.order.infrastructure.persistence.promotion.repository;

import es.ugarrio.arqui.order.infrastructure.persistence.promotion.entity.CouponRedemptionEntity;
import org.springframework.data.jdbc.repository.query.Query;
import org.springframework.data.repository.CrudRepository;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

/** Repositorio interno del canje. "Activo" = status &lt;&gt; 'RELEASED' (PENDING o CONFIRMED, I-20). */
public interface SpringDataCouponRedemptionRepository
        extends CrudRepository<CouponRedemptionEntity, UUID> {

    Optional<CouponRedemptionEntity> findByOrderId(UUID orderId);

    @Query("SELECT COUNT(*) FROM promo_redemption WHERE coupon_id = :couponId AND status <> 'RELEASED'")
    long countActive(@Param("couponId") UUID couponId);

    @Query("""
            SELECT EXISTS(SELECT 1 FROM promo_redemption
                          WHERE coupon_id = :couponId AND user_id = :userId AND status <> 'RELEASED')
            """)
    boolean existsActiveForUser(@Param("couponId") UUID couponId, @Param("userId") UUID userId);
}
