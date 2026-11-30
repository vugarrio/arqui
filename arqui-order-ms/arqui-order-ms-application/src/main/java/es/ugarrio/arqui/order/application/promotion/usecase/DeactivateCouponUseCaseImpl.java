package es.ugarrio.arqui.order.application.promotion.usecase;

import es.ugarrio.arqui.order.application.port.in.promotion.DeactivateCouponUseCase;
import es.ugarrio.arqui.order.application.port.out.promotion.CouponRedemptionRepository;
import es.ugarrio.arqui.order.application.port.out.promotion.CouponRepository;
import es.ugarrio.arqui.order.application.promotion.result.CouponSummary;
import es.ugarrio.arqui.order.domain.exception.CouponNotFoundException;

import java.util.Locale;

import lombok.extern.slf4j.Slf4j;

/** UC-14: kill switch idempotente. Canjes en vuelo y pedidos existentes, intactos. */
@Slf4j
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
        log.info("Cupón {} ({}) desactivado", saved.id().value(), saved.code());
        return CouponSummary.from(saved, redemptionRepository.countActive(saved.id()));
    }
}
