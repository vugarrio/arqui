package es.ugarrio.arqui.order.application.port.in.payment;

import es.ugarrio.arqui.order.domain.shared.OrderId;

/**
 * LA FRONTERA order → payment (espejo de HandlePaymentOutcomeUseCase): al expirar un
 * pedido, order pide a payment que abandone su intento en vuelo (UC-08 paso 4) sin saber
 * nada de la máquina de estados del pago. No-op si no hay intento en vuelo.
 */
public interface AbandonInFlightPaymentUseCase {

    void execute(OrderId orderId);
}
