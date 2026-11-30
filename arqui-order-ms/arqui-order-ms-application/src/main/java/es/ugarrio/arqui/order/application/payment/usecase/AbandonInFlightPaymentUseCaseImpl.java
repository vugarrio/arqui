package es.ugarrio.arqui.order.application.payment.usecase;

import es.ugarrio.arqui.order.application.port.in.payment.AbandonInFlightPaymentUseCase;
import es.ugarrio.arqui.order.application.port.out.persistence.PaymentIntentRepository;
import es.ugarrio.arqui.order.domain.shared.OrderId;

import java.time.Clock;

import lombok.extern.slf4j.Slf4j;

/**
 * Frontera order → payment (UC-08 paso 4): el pedido expiró, payment abandona su intento
 * en vuelo. No-op si no hay intento en vuelo (I-8: la carrera timer/callback no debe
 * tumbar la transacción de expiración). Vive dentro del módulo payment (I-18).
 */
@Slf4j
public class AbandonInFlightPaymentUseCaseImpl implements AbandonInFlightPaymentUseCase {

    private final PaymentIntentRepository paymentIntentRepository;
    private final Clock clock;

    public AbandonInFlightPaymentUseCaseImpl(PaymentIntentRepository paymentIntentRepository, Clock clock) {
        this.paymentIntentRepository = paymentIntentRepository;
        this.clock = clock;
    }

    @Override
    public void execute(OrderId orderId) {
        paymentIntentRepository.findInFlightByOrderId(orderId).ifPresent(intent -> {
            intent.abandon(clock.instant());
            paymentIntentRepository.save(intent);
            log.info("Intento de pago {} abandonado (pedido {} expirado)", intent.id().value(), orderId.value());
        });
    }
}
