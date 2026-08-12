package es.ugarrio.arqui.order.application.port.in.payment;

import es.ugarrio.arqui.order.application.payment.command.StartPaymentCommand;
import es.ugarrio.arqui.order.domain.payment.PaymentIntent;

/**
 * UC-06 y UC-12: pagar y reintentar son EL MISMO caso de uso — cada invocación crea un
 * PaymentIntent NUEVO con su clave irrepetible (I-12); un rechazo recuperable deja el
 * pedido en PENDING_PAYMENT y el cliente simplemente vuelve a invocar esto.
 */
public interface StartPaymentUseCase {

    PaymentIntent execute(StartPaymentCommand command);
}
