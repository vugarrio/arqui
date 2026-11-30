package es.ugarrio.arqui.order.application.promotion.usecase;

import es.ugarrio.arqui.order.application.port.in.promotion.ValidateCouponUseCase;
import es.ugarrio.arqui.order.application.port.out.promotion.CouponRedemptionRepository;
import es.ugarrio.arqui.order.application.port.out.promotion.CouponRepository;
import es.ugarrio.arqui.order.application.promotion.result.CouponQuote;
import es.ugarrio.arqui.order.domain.promotion.CouponRejection;
import es.ugarrio.arqui.order.domain.promotion.QuoteResult;
import es.ugarrio.arqui.order.domain.shared.Money;

import java.time.Clock;
import java.util.Locale;
import java.util.UUID;

/**
 * D-F4-3: lectura simple (sin FOR UPDATE, sin efectos). LA regla vive en Coupon.quote —
 * aquí solo se aportan los datos del registro de canjes y se aplana el resultado (I-25).
 */
public class ValidateCouponUseCaseImpl implements ValidateCouponUseCase {

    private final CouponRepository couponRepository;
    private final CouponRedemptionRepository redemptionRepository;
    private final Clock clock;

    public ValidateCouponUseCaseImpl(CouponRepository couponRepository,
                                     CouponRedemptionRepository redemptionRepository,
                                     Clock clock) {
        this.couponRepository = couponRepository;
        this.redemptionRepository = redemptionRepository;
        this.clock = clock;
    }

    @Override
    public CouponQuote execute(String code, UUID userId, Money grossTotal) {
        var normalized = code == null ? "" : code.trim().toUpperCase(Locale.ROOT);
        var coupon = couponRepository.findByCode(normalized).orElse(null);
        if (coupon == null) {
            var notFound = new CouponRejection.NotFound();
            return CouponQuote.denied(normalized, notFound.code(),
                    CouponRejectionMessages.message(notFound, normalized), null);
        }
        var result = coupon.quote(grossTotal,
                redemptionRepository.countActive(coupon.id()),
                redemptionRepository.existsActiveForUser(coupon.id(), userId),
                clock.instant());
        return switch (result) {
            case QuoteResult.Granted(Money discount) -> CouponQuote.granted(coupon.code(), discount);
            case QuoteResult.Denied(CouponRejection.MinimumNotReached(Money minimum)) -> {
                var reason = new CouponRejection.MinimumNotReached(minimum);
                yield CouponQuote.denied(coupon.code(), reason.code(),
                        CouponRejectionMessages.message(reason, coupon.code()), minimum);
            }
            case QuoteResult.Denied(CouponRejection reason) -> CouponQuote.denied(coupon.code(),
                    reason.code(), CouponRejectionMessages.message(reason, coupon.code()), null);
        };
    }
}
