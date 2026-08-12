package es.ugarrio.arqui.order.domain.promotion;

import es.ugarrio.arqui.order.domain.shared.Money;

/**
 * Resultado de {@link Coupon#quote}: descuento concedido xor motivo de rechazo.
 * Los dos caminos que lo consumen (consulta sin efectos del carrito, canje bajo lock
 * del checkout) hacen switch exhaustivo sobre él — una regla, un sitio (D-F4-3).
 */
public sealed interface QuoteResult {

    record Granted(Money discount) implements QuoteResult {
    }

    record Denied(CouponRejection reason) implements QuoteResult {
    }
}
