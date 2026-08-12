package es.ugarrio.arqui.order.application.payment.usecase;

import es.ugarrio.arqui.order.application.order.command.PaymentOutcomeCommand;
import es.ugarrio.arqui.order.application.order.result.PaymentOutcomeResult;
import es.ugarrio.arqui.order.application.payment.command.BankCallbackCommand;
import es.ugarrio.arqui.order.application.port.in.order.HandlePaymentOutcomeUseCase;
import es.ugarrio.arqui.order.application.port.in.payment.HandleBankCallbackUseCase;
import es.ugarrio.arqui.order.application.port.out.payment.BankPaymentGateway;
import es.ugarrio.arqui.order.application.port.out.persistence.PaymentIntentRepository;
import es.ugarrio.arqui.order.domain.exception.PaymentIntentNotFoundException;
import es.ugarrio.arqui.order.domain.payment.PaymentIntent;

import java.time.Clock;
import java.time.Instant;

import lombok.extern.slf4j.Slf4j;

/**
 * UC-07: el callback asíncrono del banco (ya verificado HMAC por el ACL). Coordina el
 * desenlace intent → pedido en UNA transacción física (decisión 2 del diseño): el intent
 * y el pedido comparten proceso y BD, así que la coherencia se da con una única tx y la
 * frontera se respeta hablando al pedido por HandlePaymentOutcomeUseCase, no por su modelo.
 *
 * I-13 (idempotencia): el callback crudo se registra SIEMPRE; si el intent ya está resuelto
 * (mismo callback repetido), se responde OK sin re-procesar. Carrera con el timer: si el
 * pedido ya expiró, el intent se autoriza y se ordena la devolución automática — el pedido
 * nunca resucita.
 *
 * A diferencia de StartPayment, este caso de uso SÍ lleva proxy transaccional: el pedido y
 * el intent deben commitear juntos, o un reintento del callback vería el pedido ya no
 * cobrable tras un fallo parcial y pediría un reembolso sobre un cobro legítimo.
 * requestRefund() (rama de carrera con el timer) es una llamada al banco, pero el adapter la
 * difiere a after-commit, así que no retiene la transacción esperando red.
 */
@Slf4j
public class HandleBankCallbackUseCaseImpl implements HandleBankCallbackUseCase {

    private final PaymentIntentRepository paymentIntentRepository;
    private final HandlePaymentOutcomeUseCase handlePaymentOutcome;
    private final BankPaymentGateway bankPaymentGateway;
    private final Clock clock;

    public HandleBankCallbackUseCaseImpl(PaymentIntentRepository paymentIntentRepository,
                                         HandlePaymentOutcomeUseCase handlePaymentOutcome,
                                         BankPaymentGateway bankPaymentGateway,
                                         Clock clock) {
        this.paymentIntentRepository = paymentIntentRepository;
        this.handlePaymentOutcome = handlePaymentOutcome;
        this.bankPaymentGateway = bankPaymentGateway;
        this.clock = clock;
    }

    @Override
    public void execute(BankCallbackCommand command) {
        var intent = paymentIntentRepository.findByIdempotencyKey(command.paymentReference())
                .orElseThrow(() -> new PaymentIntentNotFoundException(command.paymentReference()));

        var now = clock.instant();
        intent.recordCallback(command.rawPayload(), now); // auditoría SIEMPRE

        // I-13: callback repetido sobre intent ya resuelto → registrar y salir (un solo efecto).
        if (intent.isTerminallyResolved()) {
            paymentIntentRepository.save(intent);
            log.info("Callback duplicado ignorado: intent {} ya resuelto", intent.id().value());
            return;
        }

        switch (command.outcome()) {
            case AUTHORIZED -> handleAuthorized(intent, now);
            case REJECTED -> handleRejected(intent, command, now);
        }
        paymentIntentRepository.save(intent);
    }

    private void handleAuthorized(PaymentIntent intent, Instant now) {
        intent.authorize(now); // desde SUBMITTED o ABANDONED (callback tardío)
        var result = handlePaymentOutcome.execute(
                new PaymentOutcomeCommand(intent.orderId(), PaymentOutcomeCommand.PaymentOutcome.AUTHORIZED));

        // Carrera con el timer (I-13): el pedido ya no es cobrable → devolución automática.
        if (result == PaymentOutcomeResult.ORDER_NOT_CHARGEABLE) {
            bankPaymentGateway.requestRefund(intent);
            intent.refund(now);
            log.info("Pago autorizado sobre pedido {} ya no cobrable: reembolso solicitado (intent {})",
                    intent.orderId().value(), intent.id().value());
        }
    }

    private void handleRejected(PaymentIntent intent, BankCallbackCommand command, Instant now) {
        intent.reject(command.failureCode(), command.recoverable(), now);
        var outcome = command.recoverable()
                ? PaymentOutcomeCommand.PaymentOutcome.REJECTED_RECOVERABLE   // UC-12: sigue PENDING
                : PaymentOutcomeCommand.PaymentOutcome.REJECTED_DEFINITIVE;    // → PAYMENT_FAILED
        handlePaymentOutcome.execute(new PaymentOutcomeCommand(intent.orderId(), outcome));
        log.info("Pago rechazado (intent {}): {} — {}", intent.id().value(), command.failureCode(),
                command.recoverable() ? "recuperable, pedido sigue pendiente" : "definitivo");
    }
}
