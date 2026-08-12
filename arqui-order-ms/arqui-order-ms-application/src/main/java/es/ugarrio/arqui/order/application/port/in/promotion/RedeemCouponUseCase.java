package es.ugarrio.arqui.order.application.port.in.promotion;

import es.ugarrio.arqui.order.application.promotion.result.RedeemedCoupon;
import es.ugarrio.arqui.order.domain.shared.Money;
import es.ugarrio.arqui.order.domain.shared.OrderId;

import java.util.UUID;

/**
 * UC-18: el canje real, DENTRO de la transacción del checkout (I-19). Valida bajo lock
 * del cupón (D-F4-2) y registra el canje PENDING. Si el cupón no puede canjearse lanza
 * CouponRejectedException → el checkout entero hace rollback (nada se crea).
 * Orden de locks: el checkout llama a esto ANTES de bloquear stock.
 */
public interface RedeemCouponUseCase {

    RedeemedCoupon execute(String code, UUID userId, OrderId orderId, Money grossTotal);
}
