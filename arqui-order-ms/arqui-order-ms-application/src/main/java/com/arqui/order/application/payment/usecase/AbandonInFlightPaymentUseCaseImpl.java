package com.arqui.order.application.payment.usecase;

import com.arqui.order.application.port.in.payment.AbandonInFlightPaymentUseCase;
import com.arqui.order.application.port.out.persistence.PaymentIntentRepository;
import com.arqui.order.domain.shared.OrderId;

import java.time.Clock;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Frontera order → payment (UC-08 paso 4): el pedido expiró, payment abandona su intento
 * en vuelo. No-op si no hay intento en vuelo (I-8: la carrera timer/callback no debe
 * tumbar la transacción de expiración). Vive dentro del módulo payment (I-18).
 */
public class AbandonInFlightPaymentUseCaseImpl implements AbandonInFlightPaymentUseCase {

    private static final Logger log = LoggerFactory.getLogger(AbandonInFlightPaymentUseCaseImpl.class);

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
