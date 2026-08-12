package es.ugarrio.arqui.order.application.port.in.order;

import es.ugarrio.arqui.order.domain.shared.OrderId;

import java.util.List;

/**
 * UC-08 (fase de búsqueda): candidatos a expirar — PENDING_PAYMENT con expires_at vencido.
 * El scheduler (infra) los recorre invocando {@link ExpireOrderUseCase} UNA TRANSACCIÓN
 * POR PEDIDO. Sin claim distribuido: la idempotencia de ExpireOrder absorbe que dos
 * instancias vean el mismo candidato (diseño §4.4, decisión 1).
 */
public interface FindOrdersDueForExpirationUseCase {

    List<OrderId> execute(int limit);
}
