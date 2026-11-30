package es.ugarrio.arqui.order.infrastructure.persistence.promotion.mapper;

import es.ugarrio.arqui.order.domain.promotion.Coupon;
import es.ugarrio.arqui.order.domain.promotion.CouponId;
import es.ugarrio.arqui.order.domain.promotion.CouponRedemption;
import es.ugarrio.arqui.order.domain.promotion.DiscountType;
import es.ugarrio.arqui.order.domain.promotion.RedemptionId;
import es.ugarrio.arqui.order.domain.promotion.RedemptionState;
import es.ugarrio.arqui.order.domain.shared.Money;
import es.ugarrio.arqui.order.domain.shared.OrderId;
import es.ugarrio.arqui.order.infrastructure.persistence.promotion.entity.CouponEntity;
import es.ugarrio.arqui.order.infrastructure.persistence.promotion.entity.CouponRedemptionEntity;

import java.time.Instant;

/**
 * Mapper explícito entity ↔ domain del módulo promotion. El tipo de descuento y el estado
 * del canje (sealed) se serializan a token; la reconstrucción hace switch exhaustivo —
 * un tipo o estado nuevo rompe la compilación aquí, que es el aviso que queremos.
 */
public final class PromotionPersistenceMapper {

    private static final String CURRENCY = "EUR";

    private PromotionPersistenceMapper() {
    }

    // ------------------------------------------------------------------ cupón

    public static CouponEntity toEntity(Coupon coupon) {
        var value = switch (coupon.discountType()) {
            case DiscountType.Percent(int pct) -> java.math.BigDecimal.valueOf(pct);
            case DiscountType.FixedAmount(Money amount) -> amount.amount();
        };
        return new CouponEntity(
                coupon.id().value(),
                coupon.code(),
                coupon.discountType().label(),
                value,
                coupon.minOrderAmount() == null ? null : coupon.minOrderAmount().amount(),
                coupon.validFrom(),
                coupon.validUntil(),
                coupon.maxRedemptions(),
                coupon.isActive(),
                coupon.createdAt(),
                coupon.createdBy(),
                coupon.version());
    }

    public static Coupon toDomain(CouponEntity e) {
        var type = switch (e.discountType()) {
            case "PERCENT" -> new DiscountType.Percent(e.discountValue().intValueExact());
            case "FIXED_AMOUNT" -> new DiscountType.FixedAmount(Money.of(e.discountValue(), CURRENCY));
            default -> throw new IllegalStateException(
                    "Tipo de descuento desconocido en BD: " + e.discountType());
        };
        return Coupon.reconstitute(
                CouponId.of(e.id()),
                e.code(),
                type,
                e.minOrderAmount() == null ? null : Money.of(e.minOrderAmount(), CURRENCY),
                e.validFrom(),
                e.validUntil(),
                e.maxRedemptions(),
                e.createdAt(),
                e.createdBy(),
                e.active(),
                e.version());
    }

    // ------------------------------------------------------------------ canje

    public static CouponRedemptionEntity toEntity(CouponRedemption redemption) {
        return new CouponRedemptionEntity(
                redemption.id().value(),
                redemption.couponId().value(),
                redemption.orderId().value(),
                redemption.userId(),
                redemption.discountAmount().amount(),
                redemption.discountAmount().currency(),
                redemption.state().label(),
                redemption.createdAt(),
                resolvedAt(redemption.state()),
                redemption.version());
    }

    public static CouponRedemption toDomain(CouponRedemptionEntity e) {
        var state = switch (e.status()) {
            case "PENDING" -> new RedemptionState.Pending();
            case "CONFIRMED" -> new RedemptionState.Confirmed(e.resolvedAt());
            case "RELEASED" -> new RedemptionState.Released(e.resolvedAt());
            default -> throw new IllegalStateException("Estado de canje desconocido en BD: " + e.status());
        };
        return CouponRedemption.reconstitute(
                RedemptionId.of(e.id()),
                CouponId.of(e.couponId()),
                OrderId.of(e.orderId()),
                e.userId(),
                Money.of(e.discountAmount(), e.currency()),
                e.createdAt(),
                state,
                e.version());
    }

    private static Instant resolvedAt(RedemptionState state) {
        return switch (state) {
            case RedemptionState.Pending() -> null;
            case RedemptionState.Confirmed(Instant at) -> at;
            case RedemptionState.Released(Instant at) -> at;
        };
    }
}
