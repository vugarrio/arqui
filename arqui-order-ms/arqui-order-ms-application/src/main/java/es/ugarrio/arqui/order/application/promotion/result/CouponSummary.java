package es.ugarrio.arqui.order.application.promotion.result;

import es.ugarrio.arqui.order.domain.promotion.Coupon;
import es.ugarrio.arqui.order.domain.promotion.DiscountType;
import es.ugarrio.arqui.order.domain.shared.Money;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Vista PLANA del cupón para administración (UC-13/14/15): los controllers no pueden
 * depender del modelo de promotion (I-25). activeRedemptions = PENDING + CONFIRMED (I-20).
 */
public record CouponSummary(UUID id, String code, String type, BigDecimal value,
                            Money minOrderAmount, Instant validFrom, Instant validUntil,
                            Integer maxRedemptions, boolean active, long activeRedemptions,
                            Instant createdAt) {

    public static CouponSummary from(Coupon coupon, long activeRedemptions) {
        var value = switch (coupon.discountType()) {
            case DiscountType.Percent(int pct) -> BigDecimal.valueOf(pct);
            case DiscountType.FixedAmount(Money amount) -> amount.amount();
        };
        return new CouponSummary(coupon.id().value(), coupon.code(), coupon.discountType().label(),
                value, coupon.minOrderAmount(), coupon.validFrom(), coupon.validUntil(),
                coupon.maxRedemptions(), coupon.isActive(), activeRedemptions, coupon.createdAt());
    }
}
