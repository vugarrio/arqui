package es.ugarrio.arqui.order.domain.fixture;

import es.ugarrio.arqui.order.domain.promotion.Coupon;
import es.ugarrio.arqui.order.domain.promotion.CouponId;
import es.ugarrio.arqui.order.domain.promotion.DiscountType;
import es.ugarrio.arqui.order.domain.shared.Money;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/** Fixtures del módulo promotion: cupones realistas de la tienda. */
public final class PromotionFixture {

    public static final Instant NOW = OrderFixture.NOW;
    public static final UUID MANAGER_ID = UUID.fromString("00000000-0000-0000-0000-0000000000bb");

    private PromotionFixture() {
    }

    public static Money eur(String amount) {
        return Money.of(new BigDecimal(amount), "EUR");
    }

    /** VERANO10: 10 %, ventana de 30 días alrededor de NOW, 100 usos, sin mínimo. */
    public static Coupon percent10() {
        return Coupon.create(CouponId.newId(), "VERANO10", new DiscountType.Percent(10),
                null, NOW.minus(Duration.ofDays(1)), NOW.plus(Duration.ofDays(30)),
                100, NOW, MANAGER_ID);
    }

    /** BIENVENIDA5: 5 € fijos con mínimo de compra de 30 € (I-21), usos ilimitados. */
    public static Coupon fixed5Min30() {
        return Coupon.create(CouponId.newId(), "BIENVENIDA5",
                new DiscountType.FixedAmount(eur("5.00")), eur("30.00"),
                NOW.minus(Duration.ofDays(1)), NOW.plus(Duration.ofDays(30)),
                null, NOW, MANAGER_ID);
    }
}
