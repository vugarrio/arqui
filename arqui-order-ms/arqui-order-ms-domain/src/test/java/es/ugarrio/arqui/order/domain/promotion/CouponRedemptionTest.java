package es.ugarrio.arqui.order.domain.promotion;

import es.ugarrio.arqui.order.domain.exception.InvalidCouponDataException;
import es.ugarrio.arqui.order.domain.shared.Money;
import es.ugarrio.arqui.order.domain.shared.OrderId;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("CouponRedemption — el canje es una reserva (I-22 = I-8): PENDING → CONFIRMED xor RELEASED")
class CouponRedemptionTest {

    private static final Instant NOW = Instant.parse("2026-07-08T10:00:00Z");
    private static final UUID USER = UUID.randomUUID();

    private static CouponRedemption pending() {
        return CouponRedemption.redeem(RedemptionId.newId(), CouponId.newId(), OrderId.newId(),
                USER, Money.of(new BigDecimal("10.00"), "EUR"), NOW);
    }

    @Test
    @DisplayName("nace PENDING en la transacción del checkout (I-19)")
    void bornPending() {
        var redemption = pending();

        assertThat(redemption.isPending()).isTrue();
        assertThat(redemption.state()).isInstanceOf(RedemptionState.Pending.class);
    }

    @Test
    @DisplayName("confirm con PAID; release con EXPIRED/PAYMENT_FAILED — un solo desenlace")
    void singleOutcome() {
        var confirmed = pending();
        var released = pending();

        confirmed.confirm(NOW.plusSeconds(60));
        released.release(NOW.plusSeconds(900));

        assertThat(confirmed.state()).isEqualTo(new RedemptionState.Confirmed(NOW.plusSeconds(60)));
        assertThat(released.state()).isEqualTo(new RedemptionState.Released(NOW.plusSeconds(900)));
    }

    @Test
    @DisplayName("resolver un canje ya resuelto es no-op (carrera timer/callback, como la reserva)")
    void resolutionIsIdempotent() {
        var redemption = pending();
        redemption.confirm(NOW.plusSeconds(60));

        redemption.confirm(NOW.plusSeconds(120)); // repetido: conserva el primero
        redemption.release(NOW.plusSeconds(180)); // cruzado: no-op, no degrada un CONFIRMED

        assertThat(redemption.state()).isEqualTo(new RedemptionState.Confirmed(NOW.plusSeconds(60)));
    }

    @Test
    @DisplayName("el canje exige cupón, pedido, cliente e importe > 0")
    void validation() {
        assertThatThrownBy(() -> CouponRedemption.redeem(RedemptionId.newId(), null, OrderId.newId(),
                USER, Money.of(new BigDecimal("10.00"), "EUR"), NOW))
                .isInstanceOf(InvalidCouponDataException.class);
        assertThatThrownBy(() -> CouponRedemption.redeem(RedemptionId.newId(), CouponId.newId(),
                OrderId.newId(), USER, Money.zero("EUR"), NOW))
                .isInstanceOf(InvalidCouponDataException.class);
    }
}
