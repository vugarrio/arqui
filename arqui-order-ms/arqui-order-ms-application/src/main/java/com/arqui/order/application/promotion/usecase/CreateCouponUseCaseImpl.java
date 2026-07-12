package com.arqui.order.application.promotion.usecase;

import com.arqui.order.application.port.in.promotion.CreateCouponUseCase;
import com.arqui.order.application.port.out.promotion.CouponRepository;
import com.arqui.order.application.promotion.command.CreateCouponCommand;
import com.arqui.order.application.promotion.result.CouponSummary;
import com.arqui.order.domain.exception.CouponCodeTakenException;
import com.arqui.order.domain.exception.InvalidCouponDataException;
import com.arqui.order.domain.promotion.Coupon;
import com.arqui.order.domain.promotion.CouponId;
import com.arqui.order.domain.promotion.DiscountType;
import com.arqui.order.domain.shared.Money;

import java.time.Clock;
import java.util.Locale;

/**
 * UC-13. Traduce el tipo plano del comando a DiscountType; toda la validación I-21 es de
 * la factoría del dominio. El pre-chequeo de código duplicado es cortesía (mensaje limpio);
 * el unique constraint de promo_coupon es la última defensa ante la carrera.
 */
public class CreateCouponUseCaseImpl implements CreateCouponUseCase {

    private static final String CURRENCY = "EUR";

    private final CouponRepository couponRepository;
    private final Clock clock;

    public CreateCouponUseCaseImpl(CouponRepository couponRepository, Clock clock) {
        this.couponRepository = couponRepository;
        this.clock = clock;
    }

    @Override
    public CouponSummary execute(CreateCouponCommand command) {
        var normalized = command.code() == null ? ""
                : command.code().trim().toUpperCase(Locale.ROOT);
        if (couponRepository.existsByCode(normalized)) {
            throw new CouponCodeTakenException(normalized);
        }
        var coupon = Coupon.create(CouponId.newId(), command.code(), toDiscountType(command),
                command.minOrderAmount(), command.validFrom(), command.validUntil(),
                command.maxRedemptions(), clock.instant(), command.createdBy());
        var saved = couponRepository.save(coupon);
        return CouponSummary.from(saved, 0);
    }

    private DiscountType toDiscountType(CreateCouponCommand command) {
        if (command.value() == null) {
            throw new InvalidCouponDataException("El cupón requiere valor de descuento");
        }
        return switch (command.type()) {
            case "PERCENT" -> {
                try {
                    yield new DiscountType.Percent(command.value().intValueExact());
                } catch (ArithmeticException e) {
                    throw new InvalidCouponDataException(
                            "El porcentaje debe ser entero (1-90): " + command.value());
                }
            }
            case "FIXED_AMOUNT" -> new DiscountType.FixedAmount(Money.of(command.value(), CURRENCY));
            case null, default -> throw new InvalidCouponDataException(
                    "Tipo de descuento desconocido: " + command.type());
        };
    }
}
