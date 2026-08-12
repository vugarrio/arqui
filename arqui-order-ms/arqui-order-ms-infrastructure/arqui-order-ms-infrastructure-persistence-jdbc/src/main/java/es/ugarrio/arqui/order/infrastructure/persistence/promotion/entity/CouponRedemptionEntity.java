package es.ugarrio.arqui.order.infrastructure.persistence.promotion.entity;

import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.Version;
import org.springframework.data.relational.core.mapping.Column;
import org.springframework.data.relational.core.mapping.Table;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Canje (promo_redemption): PENDING → CONFIRMED xor RELEASED. order_id es referencia
 * lógica SIN FK a orders (frontera I-25, misma regla que pay_payment_intent). El índice
 * único parcial (coupon_id, user_id) WHERE status &lt;&gt; 'RELEASED' protege I-20 en BD.
 */
@Table("promo_redemption")
public record CouponRedemptionEntity(
        @Id UUID id,
        @Column("coupon_id") UUID couponId,
        @Column("order_id") UUID orderId,
        @Column("user_id") UUID userId,
        @Column("discount_amount") BigDecimal discountAmount,
        String currency,
        String status,
        @Column("created_at") Instant createdAt,
        @Column("resolved_at") Instant resolvedAt,
        @Version long version) {
}
