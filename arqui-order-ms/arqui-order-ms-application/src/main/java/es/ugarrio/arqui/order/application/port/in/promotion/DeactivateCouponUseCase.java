package es.ugarrio.arqui.order.application.port.in.promotion;

import es.ugarrio.arqui.order.application.promotion.result.CouponSummary;

/**
 * UC-14: kill switch. Idempotente. Los canjes PENDING en vuelo siguen su curso y los
 * pedidos existentes no se tocan (snapshot I-23) — solo se impiden canjes nuevos.
 */
public interface DeactivateCouponUseCase {

    CouponSummary execute(String code);
}
