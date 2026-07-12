package com.arqui.order.application.promotion.usecase;

import com.arqui.order.application.port.in.promotion.RedeemCouponUseCase;
import com.arqui.order.application.port.out.promotion.CouponRedemptionRepository;
import com.arqui.order.application.port.out.promotion.CouponRepository;
import com.arqui.order.application.promotion.result.RedeemedCoupon;
import com.arqui.order.domain.exception.CouponRejectedException;
import com.arqui.order.domain.promotion.CouponRedemption;
import com.arqui.order.domain.promotion.CouponRejection;
import com.arqui.order.domain.promotion.DiscountType;
import com.arqui.order.domain.promotion.QuoteResult;
import com.arqui.order.domain.promotion.RedemptionId;
import com.arqui.order.domain.shared.Money;
import com.arqui.order.domain.shared.OrderId;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.Locale;
import java.util.UUID;

/**
 * UC-18, dentro de LA transacción del checkout (I-19): FOR UPDATE sobre el cupón
 * (D-F4-2: serializa los canjes; el COUNT bajo el lock es consistente), MISMA regla
 * Coupon.quote que la consulta del carrito, canje PENDING si concedido. Cualquier
 * rechazo lanza → rollback total (ni pedido, ni reserva, ni canje).
 */
public class RedeemCouponUseCaseImpl implements RedeemCouponUseCase {

    private static final Logger log = LoggerFactory.getLogger(RedeemCouponUseCaseImpl.class);

    private final CouponRepository couponRepository;
    private final CouponRedemptionRepository redemptionRepository;
    private final Clock clock;

    public RedeemCouponUseCaseImpl(CouponRepository couponRepository,
                                   CouponRedemptionRepository redemptionRepository,
                                   Clock clock) {
        this.couponRepository = couponRepository;
        this.redemptionRepository = redemptionRepository;
        this.clock = clock;
    }

    @Override
    public RedeemedCoupon execute(String code, UUID userId, OrderId orderId, Money grossTotal) {
        var normalized = code == null ? "" : code.trim().toUpperCase(Locale.ROOT);
        var coupon = couponRepository.findByCodeLocking(normalized)
                .orElseThrow(() -> {
                    log.info("Cupón {} rechazado: no encontrado", normalized);
                    return new CouponRejectedException(
                            new CouponRejection.NotFound().code(),
                            CouponRejectionMessages.message(new CouponRejection.NotFound(), normalized));
                });

        var result = coupon.quote(grossTotal,
                redemptionRepository.countActive(coupon.id()),
                redemptionRepository.existsActiveForUser(coupon.id(), userId),
                clock.instant());

        var discount = switch (result) {
            case QuoteResult.Granted(Money granted) -> granted;
            case QuoteResult.Denied(CouponRejection reason) -> {
                log.info("Cupón {} rechazado para pedido {}: {}", coupon.code(), orderId.value(), reason.code());
                throw new CouponRejectedException(reason.code(), CouponRejectionMessages.message(reason, coupon.code()));
            }
        };

        redemptionRepository.save(CouponRedemption.redeem(RedemptionId.newId(), coupon.id(),
                orderId, userId, discount, clock.instant()));

        var value = switch (coupon.discountType()) {
            case DiscountType.Percent(int pct) -> BigDecimal.valueOf(pct);
            case DiscountType.FixedAmount(Money fixed) -> fixed.amount();
        };
        log.info("Cupón {} canjeado para pedido {}: descuento {} {}", coupon.code(), orderId.value(),
                discount.amount(), discount.currency());
        return new RedeemedCoupon(coupon.code(), coupon.discountType().label(), value, discount);
    }
}
