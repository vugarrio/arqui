package es.ugarrio.arqui.order.application.promotion.usecase;

import es.ugarrio.arqui.order.application.port.in.promotion.CreateCouponUseCase;
import es.ugarrio.arqui.order.application.port.out.promotion.CouponRepository;
import es.ugarrio.arqui.order.application.promotion.command.CreateCouponCommand;
import es.ugarrio.arqui.order.application.promotion.result.CouponSummary;
import es.ugarrio.arqui.order.domain.exception.CouponCodeTakenException;
import es.ugarrio.arqui.order.domain.exception.InvalidCouponDataException;
import es.ugarrio.arqui.order.domain.promotion.Coupon;
import es.ugarrio.arqui.order.domain.promotion.CouponId;
import es.ugarrio.arqui.order.domain.promotion.DiscountType;
import es.ugarrio.arqui.order.domain.shared.Money;

import java.time.Clock;
import java.util.Locale;

import lombok.extern.slf4j.Slf4j;

/**
 * UC-13. Traduce el tipo plano del comando a DiscountType; toda la validación I-21 es de
 * la factoría del dominio. El pre-chequeo de código duplicado es cortesía (mensaje limpio);
 * el unique constraint de promo_coupon es la última defensa ante la carrera.
 */
@Slf4j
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
            log.info("Cupón {} rechazado: código ya existente", normalized);
            throw new CouponCodeTakenException(normalized);
        }
        var discountType = toDiscountType(command);
        var coupon = Coupon.create(CouponId.newId(), command.code(), discountType,
                command.minOrderAmount(), command.validFrom(), command.validUntil(),
                command.maxRedemptions(), clock.instant(), command.createdBy());
        var saved = couponRepository.save(coupon);
        log.info("Cupón {} ({}) creado: tipo {}, máx. canjes {}",
                saved.id().value(), saved.code(), discountType.label(), command.maxRedemptions());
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
