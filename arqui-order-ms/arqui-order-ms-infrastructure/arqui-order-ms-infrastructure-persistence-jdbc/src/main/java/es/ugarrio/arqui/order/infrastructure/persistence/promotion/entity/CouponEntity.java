package es.ugarrio.arqui.order.infrastructure.persistence.promotion.entity;

import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.Version;
import org.springframework.data.relational.core.mapping.Column;
import org.springframework.data.relational.core.mapping.Table;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Catálogo de cupones (promo_coupon, I-25). Casi inmutable: la única mutación legal es
 * active=false. min_order_amount NULL salvo FIXED_AMOUNT (I-21).
 */
@Table("promo_coupon")
public record CouponEntity(
        @Id UUID id,
        String code,
        @Column("discount_type") String discountType,
        @Column("discount_value") BigDecimal discountValue,
        @Column("min_order_amount") BigDecimal minOrderAmount,
        @Column("valid_from") Instant validFrom,
        @Column("valid_until") Instant validUntil,
        @Column("max_redemptions") Integer maxRedemptions,
        boolean active,
        @Column("created_at") Instant createdAt,
        @Column("created_by") UUID createdBy,
        @Version long version) {
}
