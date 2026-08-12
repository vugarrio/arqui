package es.ugarrio.arqui.order.application.port.in.order;

import es.ugarrio.arqui.order.domain.shared.OrderId;

/**
 * UC-08 (fase de ejecución): pedido → EXPIRED + reserva LIBERADA + OrderExpired a outbox
 * + intento en vuelo → ABANDONED, todo en UNA transacción (I-10).
 *
 * @return false si el pedido ya no era expirable (otra instancia u otro desenlace llegó
 * antes) — no-op, nunca error: es la garantía multi-instancia del timer.
 */
public interface ExpireOrderUseCase {

    boolean execute(OrderId orderId);
}
