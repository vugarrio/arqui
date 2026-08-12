package es.ugarrio.arqui.order.application.port.in.promotion;

import es.ugarrio.arqui.order.domain.shared.OrderId;

/**
 * UC-19: el desenlace del canje viaja con la transición del pedido, en la MISMA
 * transacción (I-22) — lo invocan HandlePaymentOutcome (PAID → confirm;
 * PAYMENT_FAILED definitivo → release) y ExpireOrder (EXPIRED → release).
 * Idempotente y no-op si el pedido no llevó cupón: los llamantes no preguntan antes.
 */
public interface ResolveCouponRedemptionUseCase {

    void confirm(OrderId orderId);

    void release(OrderId orderId);
}
