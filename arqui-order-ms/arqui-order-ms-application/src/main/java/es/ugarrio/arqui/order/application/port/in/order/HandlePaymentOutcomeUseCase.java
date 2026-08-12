package es.ugarrio.arqui.order.application.port.in.order;

import es.ugarrio.arqui.order.application.order.command.PaymentOutcomeCommand;
import es.ugarrio.arqui.order.application.order.result.PaymentOutcomeResult;

/**
 * LA FRONTERA payment → order (I-18, decisión 2 del diseño): el módulo payment comunica
 * desenlaces ("el pedido X quedó autorizado/rechazado") por esta interfaz, nunca tocando
 * el modelo del pedido. La respuesta le dice a payment si el cobro cayó sobre un pedido
 * ya no cobrable (EXPIRED) → devolución automática.
 *
 * No lo expone ningún adapter REST: solo lo invoca el módulo payment, en proceso y en la
 * misma transacción física del callback. El día que payment se extraiga a micro, esta
 * interfaz se convierte en el contrato de eventos entre ambos.
 */
public interface HandlePaymentOutcomeUseCase {

    PaymentOutcomeResult execute(PaymentOutcomeCommand command);
}
