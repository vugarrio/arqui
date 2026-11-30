package es.ugarrio.arqui.order.application.port.out.payment;

import es.ugarrio.arqui.order.domain.payment.PaymentIntent;

/**
 * ACL hacia el banco (mock en fase 2): el vocabulario del banco NO contamina el dominio
 * de pagos — el adapter traduce en ambas direcciones y mapea los códigos de rechazo a
 * recuperable/definitivo (A-10). SOLO lo usa el módulo payment (I-18).
 */
public interface BankPaymentGateway {

    /**
     * Envía el cobro. La referencia de cobro que viaja al banco es la clave de
     * idempotencia del intento: el callback siempre es correlacionable, incluso si el
     * proceso muere entre el submit y el commit (diseño §4.4).
     *
     * @return referencia asignada por el banco
     */
    String submitCharge(PaymentIntent intent);

    /**
     * Devolución (callback tardío sobre pedido EXPIRED, o cancelación en fase 3). Se invoca
     * dentro de la transacción de HandleBankCallback (intent + pedido en un mismo commit,
     * I-13); el adapter puede diferir la llamada real al banco a after-commit para no
     * retener la conexión durante la espera de red ni notificar al banco antes de tener el
     * commit local firme.
     */
    void requestRefund(PaymentIntent intent);
}
