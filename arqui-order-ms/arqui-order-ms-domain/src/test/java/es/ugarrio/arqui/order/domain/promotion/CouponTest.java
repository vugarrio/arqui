package es.ugarrio.arqui.order.domain.promotion;

import es.ugarrio.arqui.order.domain.exception.InvalidCouponDataException;
import es.ugarrio.arqui.order.domain.fixture.PromotionFixture;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static es.ugarrio.arqui.order.domain.fixture.PromotionFixture.MANAGER_ID;
import static es.ugarrio.arqui.order.domain.fixture.PromotionFixture.NOW;
import static es.ugarrio.arqui.order.domain.fixture.PromotionFixture.eur;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("Coupon — catálogo del módulo promotion (I-21) y LA regla de canje (quote)")
class CouponTest {

    @Nested
    @DisplayName("create — validación I-21 al nacer, no al canjear")
    class Create {

        @Test
        @DisplayName("normaliza el código: trim y MAYÚSCULAS")
        void normalizesCode() {
            var coupon = Coupon.create(CouponId.newId(), "  verano10 ",
                    new DiscountType.Percent(10), null,
                    NOW, NOW.plus(Duration.ofDays(1)), null, NOW, MANAGER_ID);

            assertThat(coupon.code()).isEqualTo("VERANO10");
            assertThat(coupon.isActive()).isTrue();
        }

        @Test
        @DisplayName("rechaza códigos fuera del alfabeto A-Z 0-9 - _ o demasiado cortos")
        void rejectsInvalidCodes() {
            assertThatThrownBy(() -> Coupon.create(CouponId.newId(), "A€B",
                    new DiscountType.Percent(10), null, NOW, NOW.plus(Duration.ofDays(1)),
                    null, NOW, MANAGER_ID))
                    .isInstanceOf(InvalidCouponDataException.class);
            assertThatThrownBy(() -> Coupon.create(CouponId.newId(), "AB",
                    new DiscountType.Percent(10), null, NOW, NOW.plus(Duration.ofDays(1)),
                    null, NOW, MANAGER_ID))
                    .isInstanceOf(InvalidCouponDataException.class);
        }

        @Test
        @DisplayName("PERCENT solo admite 1-90 (I-21): 0 y 91 revientan en el propio tipo")
        void percentBounds() {
            assertThatThrownBy(() -> new DiscountType.Percent(0))
                    .isInstanceOf(InvalidCouponDataException.class);
            assertThatThrownBy(() -> new DiscountType.Percent(91))
                    .isInstanceOf(InvalidCouponDataException.class);
        }

        @Test
        @DisplayName("FIXED exige mínimo de compra ESTRICTAMENTE mayor que su valor (I-21)")
        void fixedRequiresMinimumAboveValue() {
            var fixed = new DiscountType.FixedAmount(eur("5.00"));

            assertThatThrownBy(() -> Coupon.create(CouponId.newId(), "FIJO5", fixed, null,
                    NOW, NOW.plus(Duration.ofDays(1)), null, NOW, MANAGER_ID))
                    .isInstanceOf(InvalidCouponDataException.class)
                    .hasMessageContaining("I-21");
            assertThatThrownBy(() -> Coupon.create(CouponId.newId(), "FIJO5", fixed, eur("5.00"),
                    NOW, NOW.plus(Duration.ofDays(1)), null, NOW, MANAGER_ID))
                    .isInstanceOf(InvalidCouponDataException.class)
                    .hasMessageContaining("I-21");
        }

        @Test
        @DisplayName("la ventana exige desde < hasta y el límite de usos >= 1")
        void windowAndLimit() {
            assertThatThrownBy(() -> Coupon.create(CouponId.newId(), "MAL", new DiscountType.Percent(10),
                    null, NOW, NOW, null, NOW, MANAGER_ID))
                    .isInstanceOf(InvalidCouponDataException.class);
            assertThatThrownBy(() -> Coupon.create(CouponId.newId(), "MAL", new DiscountType.Percent(10),
                    null, NOW, NOW.plus(Duration.ofDays(1)), 0, NOW, MANAGER_ID))
                    .isInstanceOf(InvalidCouponDataException.class);
        }
    }

    @Nested
    @DisplayName("quote — los 7 motivos de rechazo y la concesión")
    class Quote {

        @Test
        @DisplayName("cupón desactivado → Inactive (kill switch, UC-14)")
        void inactive() {
            var coupon = PromotionFixture.percent10();
            coupon.deactivate();

            var result = coupon.quote(eur("100.00"), 0, false, NOW);

            assertThat(result).isInstanceOf(QuoteResult.Denied.class);
            assertThat(((QuoteResult.Denied) result).reason())
                    .isInstanceOf(CouponRejection.Inactive.class);
        }

        @Test
        @DisplayName("antes de la ventana → NotYetValid; después → Expired")
        void window() {
            var coupon = PromotionFixture.percent10();

            var before = coupon.quote(eur("100.00"), 0, false, NOW.minus(Duration.ofDays(2)));
            var after = coupon.quote(eur("100.00"), 0, false, NOW.plus(Duration.ofDays(31)));

            assertThat(((QuoteResult.Denied) before).reason())
                    .isInstanceOf(CouponRejection.NotYetValid.class);
            assertThat(((QuoteResult.Denied) after).reason())
                    .isInstanceOf(CouponRejection.Expired.class);
        }

        @Test
        @DisplayName("el cliente ya lo usó → AlreadyUsedByUser (I-20: un canje activo por cliente)")
        void alreadyUsed() {
            var result = PromotionFixture.percent10().quote(eur("100.00"), 0, true, NOW);

            assertThat(((QuoteResult.Denied) result).reason())
                    .isInstanceOf(CouponRejection.AlreadyUsedByUser.class);
        }

        @Test
        @DisplayName("usos activos = límite → Exhausted; sin límite (null) nunca se agota")
        void exhausted() {
            var limited = PromotionFixture.percent10();   // 100 usos
            var unlimited = PromotionFixture.fixed5Min30(); // ilimitado

            var denied = limited.quote(eur("100.00"), 100, false, NOW);
            var granted = unlimited.quote(eur("100.00"), 999_999, false, NOW);

            assertThat(((QuoteResult.Denied) denied).reason())
                    .isInstanceOf(CouponRejection.Exhausted.class);
            assertThat(granted).isInstanceOf(QuoteResult.Granted.class);
        }

        @Test
        @DisplayName("total bruto por debajo del mínimo → MinimumNotReached con el mínimo dentro")
        void minimumNotReached() {
            var result = PromotionFixture.fixed5Min30().quote(eur("29.99"), 0, false, NOW);

            assertThat(((QuoteResult.Denied) result).reason())
                    .isInstanceOf(CouponRejection.MinimumNotReached.class);
            var reason = (CouponRejection.MinimumNotReached) ((QuoteResult.Denied) result).reason();
            assertThat(reason.minimum()).isEqualTo(eur("30.00"));
        }

        @Test
        @DisplayName("concedido: PERCENT calcula sobre el bruto (10 % de 100 → 10.00)")
        void grantedPercent() {
            var result = PromotionFixture.percent10().quote(eur("100.00"), 5, false, NOW);

            assertThat(result).isInstanceOf(QuoteResult.Granted.class);
            assertThat(((QuoteResult.Granted) result).discount()).isEqualTo(eur("10.00"));
        }

        @Test
        @DisplayName("concedido: FIXED devuelve su valor con el mínimo alcanzado")
        void grantedFixed() {
            var result = PromotionFixture.fixed5Min30().quote(eur("30.00"), 0, false, NOW);

            assertThat(((QuoteResult.Granted) result).discount()).isEqualTo(eur("5.00"));
        }

        @Test
        @DisplayName("PERCENT redondea HALF_UP a 2 decimales (10 % de 33.33 → 3.33)")
        void percentRounding() {
            var result = PromotionFixture.percent10().quote(eur("33.33"), 0, false, NOW);

            assertThat(((QuoteResult.Granted) result).discount()).isEqualTo(eur("3.33"));
        }
    }

    @Test
    @DisplayName("deactivate es idempotente y NO existe activate (F4-A7: no se edita, se sustituye)")
    void deactivateIdempotent() {
        var coupon = PromotionFixture.percent10();

        coupon.deactivate();
        coupon.deactivate();

        assertThat(coupon.isActive()).isFalse();
    }
}
