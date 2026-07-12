package com.arqui.order.application.promotion.usecase;

import com.arqui.order.application.port.in.promotion.DeactivateCouponUseCase;
import com.arqui.order.application.port.out.promotion.CouponRedemptionRepository;
import com.arqui.order.application.port.out.promotion.CouponRepository;
import com.arqui.order.application.promotion.result.CouponSummary;
import com.arqui.order.domain.exception.CouponNotFoundException;

import java.util.Locale;

/** UC-14: kill switch idempotente. Canjes en vuelo y pedidos existentes, intactos. */
public class DeactivateCouponUseCaseImpl implements DeactivateCouponUseCase {

    private final CouponRepository couponRepository;
    private final CouponRedemptionRepository redemptionRepository;

    public DeactivateCouponUseCaseImpl(CouponRepository couponRepository,
                                       CouponRedemptionRepository redemptionRepository) {
        this.couponRepository = couponRepository;
        this.redemptionRepository = redemptionRepository;
    }

    @Override
    public CouponSummary execute(String code) {
        var normalized = code == null ? "" : code.trim().toUpperCase(Locale.ROOT);
        var coupon = couponRepository.findByCode(normalized)
                .orElseThrow(() -> new CouponNotFoundException(normalized));
        coupon.deactivate();
        var saved = couponRepository.save(coupon);
        return CouponSummary.from(saved, redemptionRepository.countActive(saved.id()));
    }
}
