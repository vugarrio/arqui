package com.arqui.order.application.order.usecase;

import com.arqui.order.application.order.command.PaymentOutcomeCommand;
import com.arqui.order.application.order.result.PaymentOutcomeResult;
import com.arqui.order.application.port.in.order.HandlePaymentOutcomeUseCase;
import com.arqui.order.application.port.in.promotion.ResolveCouponRedemptionUseCase;
import com.arqui.order.application.port.out.messaging.OrderEventPublisher;
import com.arqui.order.application.port.out.persistence.OrderRepository;
import com.arqui.order.application.port.out.persistence.StockItemRepository;
import com.arqui.order.application.port.out.persistence.StockMovementRepository;
import com.arqui.order.domain.order.Order;
import com.arqui.order.domain.order.OrderLine;
import com.arqui.order.domain.exception.OrderNotFoundException;

import java.time.Clock;
import java.time.Instant;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * El desenlace del pago aterriza en el pedido (I-10), en la MISMA transacción física que
 * el callback (decisión 2 del diseño): lo invoca HandleBankCallbackUseCaseImpl dentro del
 * módulo payment. El pedido no conoce el pago; recibe AUTHORIZED/REJECTED_* y responde si
 * el cobro cayó sobre un pedido ya no cobrable (→ payment devolverá el dinero, I-13).
 */
public class HandlePaymentOutcomeUseCaseImpl implements HandlePaymentOutcomeUseCase {

    private static final Logger log = LoggerFactory.getLogger(HandlePaymentOutcomeUseCaseImpl.class);

    private final OrderRepository orderRepository;
    private final StockItemRepository stockItemRepository;
    private final StockMovementRepository stockMovementRepository;
    private final OrderEventPublisher orderEventPublisher;
    private final ResolveCouponRedemptionUseCase resolveCouponRedemption;
    private final Clock clock;

    public HandlePaymentOutcomeUseCaseImpl(OrderRepository orderRepository,
                                           StockItemRepository stockItemRepository,
                                           StockMovementRepository stockMovementRepository,
                                           OrderEventPublisher orderEventPublisher,
                                           ResolveCouponRedemptionUseCase resolveCouponRedemption,
                                           Clock clock) {
        this.orderRepository = orderRepository;
        this.stockItemRepository = stockItemRepository;
        this.stockMovementRepository = stockMovementRepository;
        this.orderEventPublisher = orderEventPublisher;
        this.resolveCouponRedemption = resolveCouponRedemption;
        this.clock = clock;
    }

    @Override
    public PaymentOutcomeResult execute(PaymentOutcomeCommand command) {
        var order = orderRepository.findById(command.orderId())
                .orElseThrow(() -> new OrderNotFoundException(command.orderId().value().toString()));

        // Carrera con el timer (I-13): el callback llega tras EXPIRED → no cobrable.
        if (!order.isChargeable()) {
            log.info("Callback de pago ignorado: pedido {} ya no cobrable (estado: {})",
                    command.orderId().value(), order.status().getClass().getSimpleName());
            return PaymentOutcomeResult.ORDER_NOT_CHARGEABLE;
        }

        var now = clock.instant();
        return switch (command.outcome()) {
            case AUTHORIZED -> confirmPaid(order, now);
            case REJECTED_RECOVERABLE -> PaymentOutcomeResult.ORDER_KEPT_PENDING; // UC-12: reserva viva
            case REJECTED_DEFINITIVE -> failPayment(order, now);
        };
    }

    private PaymentOutcomeResult confirmPaid(Order order, Instant now) {
        order.markPaid(now); // → PAID (+ DELIVERED si 100 % digital); emite OrderPaid
        confirmReservations(order, now);
        resolveCouponRedemption.confirm(order.id()); // canje PENDING → CONFIRMED (I-22); no-op sin cupón
        orderRepository.save(order);
        orderEventPublisher.publish(order.pullDomainEvents()); // outbox, misma tx (I-10)
        log.info("Pedido {} → PAID (total {} {})", order.id().value(),
                order.total().amount(), order.total().currency());
        return PaymentOutcomeResult.ORDER_PAID;
    }

    private PaymentOutcomeResult failPayment(Order order, Instant now) {
        order.markPaymentFailed(now); // → PAYMENT_FAILED (terminal)
        releaseReservations(order, now);
        resolveCouponRedemption.release(order.id()); // el cliente recupera su cupón (F4-A5)
        orderRepository.save(order);
        log.info("Pedido {} → PAYMENT_FAILED", order.id().value());
        return PaymentOutcomeResult.ORDER_PAYMENT_FAILED;
    }

    private void confirmReservations(Order order, Instant now) {
        for (var line : order.physicalLines()) {
            var item = stockItemRepository.findByIdLocking(line.productId()).orElseThrow();
            item.confirmReservation(order.id(), now); // on_hand baja; movimiento VENTA
            stockItemRepository.save(item);
            stockMovementRepository.record(item.pullMovements());
        }
    }

    private void releaseReservations(Order order, Instant now) {
        for (OrderLine line : order.physicalLines()) {
            var item = stockItemRepository.findByIdLocking(line.productId()).orElseThrow();
            item.releaseReservation(order.id(), now);
            stockItemRepository.save(item);
        }
    }
}
