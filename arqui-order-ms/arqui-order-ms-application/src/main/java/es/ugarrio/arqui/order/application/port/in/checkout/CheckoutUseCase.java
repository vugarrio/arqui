package es.ugarrio.arqui.order.application.port.in.checkout;

import es.ugarrio.arqui.order.application.checkout.command.CheckoutCommand;
import es.ugarrio.arqui.order.domain.order.Order;

/**
 * UC-05: la transacción central — snapshot de líneas + reservas de stock + pedido en
 * PENDING_PAYMENT, todo o nada (I-6). Idempotente por clave (I-14): reenviar el mismo
 * comando devuelve el MISMO pedido. Frontera transaccional completa (bootstrap la declara).
 */
public interface CheckoutUseCase {

    Order execute(CheckoutCommand command);
}
