package es.ugarrio.arqui.order.application.port.in.payment;

import es.ugarrio.arqui.order.application.payment.command.BankCallbackCommand;

/**
 * UC-07: callback asíncrono del banco (entra por el ACL, ya verificado HMAC).
 * Idempotente (I-13): el mismo callback N veces = un solo efecto. Coordina el desenlace
 * intent → pedido en UNA transacción física (decisión 2 del diseño) a través de
 * HandlePaymentOutcomeUseCase — nunca tocando el pedido directamente.
 */
public interface HandleBankCallbackUseCase {

    void execute(BankCallbackCommand command);
}
