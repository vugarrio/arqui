package es.ugarrio.arqui.order.application.port.out.promotion;

import es.ugarrio.arqui.order.domain.promotion.CouponId;
import es.ugarrio.arqui.order.domain.promotion.CouponRedemption;
import es.ugarrio.arqui.order.domain.shared.OrderId;

import java.util.Optional;
import java.util.UUID;

/**
 * Adapter: JdbcCouponRedemptionRepository (submódulo infrastructure-promotion).
 * "Activo" = PENDING o CONFIRMED: los RELEASED devuelven el uso (F4-A5). El índice único
 * parcial (coupon_id, user_id) WHERE status &lt;&gt; 'RELEASED' es la última defensa de I-20.
 */
public interface CouponRedemptionRepository {

    CouponRedemption save(CouponRedemption redemption);

    /** Resolución del canje al transicionar el pedido (UC-19); vacío si el pedido no llevó cupón. */
    Optional<CouponRedemption> findByOrderId(OrderId orderId);

    /** Usos que descuentan del límite global (I-20). Consistente solo bajo el lock del cupón. */
    long countActive(CouponId couponId);

    /** ¿Tiene este cliente ya un canje activo de este cupón? (I-20, un uso por cliente). */
    boolean existsActiveForUser(CouponId couponId, UUID userId);
}
