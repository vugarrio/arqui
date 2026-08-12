package es.ugarrio.arqui.order.domain.promotion;

import es.ugarrio.arqui.order.domain.exception.InvalidCouponDataException;
import es.ugarrio.arqui.order.domain.shared.Money;
import es.ugarrio.arqui.order.domain.shared.OrderId;

import java.time.Instant;
import java.util.UUID;

/**
 * El canje: registro transaccional del cupón (el que compite en campaña, I-20).
 * Nace PENDING en LA transacción del checkout (I-19) y se resuelve con la transición
 * del pedido (I-22): CONFIRMED con PAID, RELEASED con EXPIRED/PAYMENT_FAILED.
 * Del pedido solo conoce su OrderId (shared) — el cupón no conoce líneas ni estados.
 *
 * Resolución IDEMPOTENTE a propósito (como releaseReservation en stock): resolver un
 * canje ya resuelto es no-op — la carrera timer/callback no debe tumbar ninguna de las
 * dos transacciones. Las anomalías reales las impide la máquina de estados del pedido
 * (un pedido EXPIRED no puede pasar a PAID), no este agregado.
 */
public class CouponRedemption {

    private final RedemptionId id;
    private final CouponId couponId;
    private final OrderId orderId;
    private final UUID userId;
    private final Money discountAmount;
    private final Instant createdAt;
    private RedemptionState state;
    private long version;

    private CouponRedemption(RedemptionId id, CouponId couponId, OrderId orderId, UUID userId,
                             Money discountAmount, Instant createdAt, RedemptionState state,
                             long version) {
        this.id = id;
        this.couponId = couponId;
        this.orderId = orderId;
        this.userId = userId;
        this.discountAmount = discountAmount;
        this.createdAt = createdAt;
        this.state = state;
        this.version = version;
    }

    /** UC-18: nace PENDING dentro de la transacción del checkout. */
    public static CouponRedemption redeem(RedemptionId id, CouponId couponId, OrderId orderId,
                                          UUID userId, Money discountAmount, Instant now) {
        if (couponId == null || orderId == null || userId == null) {
            throw new InvalidCouponDataException("El canje requiere cupón, pedido y cliente");
        }
        if (discountAmount == null || !discountAmount.isPositive()) {
            throw new InvalidCouponDataException("El canje requiere importe descontado > 0");
        }
        return new CouponRedemption(id, couponId, orderId, userId, discountAmount, now,
                new RedemptionState.Pending(), 0L);
    }

    /** Reconstitución desde persistencia. No re-valida. */
    public static CouponRedemption reconstitute(RedemptionId id, CouponId couponId, OrderId orderId,
                                                UUID userId, Money discountAmount, Instant createdAt,
                                                RedemptionState state, long version) {
        return new CouponRedemption(id, couponId, orderId, userId, discountAmount, createdAt,
                state, version);
    }

    /** UC-19: el pago llegó (misma tx que PAID). Ya resuelto → no-op. */
    public void confirm(Instant now) {
        if (state instanceof RedemptionState.Pending) {
            this.state = new RedemptionState.Confirmed(now);
        }
    }

    /** UC-19: el pedido murió sin pagar (misma tx que EXPIRED/PAYMENT_FAILED). Ya resuelto → no-op. */
    public void release(Instant now) {
        if (state instanceof RedemptionState.Pending) {
            this.state = new RedemptionState.Released(now);
        }
    }

    public boolean isPending() {
        return state instanceof RedemptionState.Pending;
    }

    public RedemptionId id() {
        return id;
    }

    public CouponId couponId() {
        return couponId;
    }

    public OrderId orderId() {
        return orderId;
    }

    public UUID userId() {
        return userId;
    }

    public Money discountAmount() {
        return discountAmount;
    }

    public Instant createdAt() {
        return createdAt;
    }

    public RedemptionState state() {
        return state;
    }

    /** Token de concurrencia (@Version). Opaco. */
    public long version() {
        return version;
    }

    /** Lo llama SOLO el adapter JDBC tras un save (regla de la casa). */
    public void applyPersistedVersion(long persistedVersion) {
        this.version = persistedVersion;
    }
}
