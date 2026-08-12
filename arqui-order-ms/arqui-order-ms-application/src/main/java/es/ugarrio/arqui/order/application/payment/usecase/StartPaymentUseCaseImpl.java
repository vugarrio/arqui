package es.ugarrio.arqui.order.application.payment.usecase;

import es.ugarrio.arqui.order.application.payment.command.StartPaymentCommand;
import es.ugarrio.arqui.order.application.port.in.payment.StartPaymentUseCase;
import es.ugarrio.arqui.order.application.port.out.payment.BankPaymentGateway;
import es.ugarrio.arqui.order.application.port.out.persistence.OrderRepository;
import es.ugarrio.arqui.order.application.port.out.persistence.PaymentIntentRepository;
import es.ugarrio.arqui.order.domain.exception.InvalidOrderStateException;
import es.ugarrio.arqui.order.domain.exception.OrderNotFoundException;
import es.ugarrio.arqui.order.domain.exception.PaymentAlreadyInFlightException;
import es.ugarrio.arqui.order.domain.payment.PaymentIntent;
import es.ugarrio.arqui.order.domain.payment.PaymentIntentId;
import es.ugarrio.arqui.order.domain.shared.Money;
import com.github.f4b6a3.uuid.UuidCreator;

import java.time.Clock;

import lombok.extern.slf4j.Slf4j;

/**
 * UC-06/UC-12 (mismo caso de uso). Vive DENTRO del módulo payment (I-18): habla con el
 * pedido solo para leer su importe y comprobar que es cobrable — nunca lo muta.
 *
 * I-12: máximo un intento EN CURSO; cada intento lleva clave irrepetible. La clave viaja
 * al banco como referencia de cobro para que el callback siempre correlacione, incluso si
 * el proceso muere entre submit y commit. submit() al banco va DESPUÉS del save del intento
 * en CREATED: si el envío falla, queda un intento CREATED que el timer abandonará — nunca
 * un cobro fantasma sin registro.
 *
 * Ese "nunca" solo se sostiene porque este caso de uso NO corre dentro de una transacción
 * única: cada save confirma por su cuenta, así que el intento en CREATED ya está en la base
 * cuando se llama al banco. Con una transacción envolviéndolo todo, una caída entre el cobro
 * y el commit haría rollback del INSERT y el cobro quedaría sin rastro local. El bean se
 * declara sin proxy en bootstrap por este motivo, no por descuido.
 */
@Slf4j
public class StartPaymentUseCaseImpl implements StartPaymentUseCase {

    private final OrderRepository orderRepository;
    private final PaymentIntentRepository paymentIntentRepository;
    private final BankPaymentGateway bankPaymentGateway;
    private final Clock clock;

    public StartPaymentUseCaseImpl(OrderRepository orderRepository,
                                   PaymentIntentRepository paymentIntentRepository,
                                   BankPaymentGateway bankPaymentGateway,
                                   Clock clock) {
        this.orderRepository = orderRepository;
        this.paymentIntentRepository = paymentIntentRepository;
        this.bankPaymentGateway = bankPaymentGateway;
        this.clock = clock;
    }

    @Override
    public PaymentIntent execute(StartPaymentCommand command) {
        var order = orderRepository.findById(command.orderId())
                .filter(o -> o.userId().equals(command.userId()))
                .orElseThrow(() -> new OrderNotFoundException(command.orderId().value().toString()));

        if (!order.isChargeable()) {
            throw new InvalidOrderStateException("SUBMITTED", order.status().label());
        }
        paymentIntentRepository.findInFlightByOrderId(order.id()).ifPresent(existing -> {
            throw new PaymentAlreadyInFlightException(order.id().value().toString());
        });

        var now = clock.instant();
        int attemptNo = paymentIntentRepository.countByOrderId(order.id()) + 1;
        String idempotencyKey = UuidCreator.getTimeOrderedEpoch().toString();
        var amount = Money.of(order.total().amount(), order.total().currency());

        var intent = PaymentIntent.create(PaymentIntentId.newId(), order.id(), attemptNo,
                amount, idempotencyKey, now);
        paymentIntentRepository.save(intent);

        String bankReference = bankPaymentGateway.submitCharge(intent); // ACL
        intent.submit(bankReference, now);
        var saved = paymentIntentRepository.save(intent);
        log.info("Intento de pago {} iniciado para pedido {} (intento #{}, importe {} {})",
                saved.id().value(), order.id().value(), attemptNo, amount.amount(), amount.currency());
        return saved;
    }
}
