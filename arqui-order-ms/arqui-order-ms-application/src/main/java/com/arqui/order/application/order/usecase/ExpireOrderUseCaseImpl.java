package com.arqui.order.application.order.usecase;

import com.arqui.order.application.port.in.order.ExpireOrderUseCase;
import com.arqui.order.application.port.in.payment.AbandonInFlightPaymentUseCase;
import com.arqui.order.application.port.in.promotion.ResolveCouponRedemptionUseCase;
import com.arqui.order.application.port.out.messaging.OrderEventPublisher;
import com.arqui.order.application.port.out.persistence.OrderRepository;
import com.arqui.order.application.port.out.persistence.StockItemRepository;
import com.arqui.order.domain.order.Order;
import com.arqui.order.domain.order.OrderStatus;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Clock;
import java.time.Instant;

/**
 * UC-08: pedido → EXPIRED + reserva LIBERADA + OrderExpired a outbox + intento en vuelo →
 * ABANDONED, todo en UNA transacción (I-10). Lo invoca el scheduler UNA VEZ POR PEDIDO.
 *
 * Idempotente y multi-instancia (decisión 1 del diseño): si el pedido ya no está
 * PENDING_PAYMENT (otra instancia lo expiró, o el pago llegó justo antes), devuelve false
 * sin tocar nada — nunca lanza. Así dos instancias del timer coexisten sin claim distribuido.
 */
public class ExpireOrderUseCaseImpl implements ExpireOrderUseCase {

    private static final Logger log = LoggerFactory.getLogger(ExpireOrderUseCaseImpl.class);

    private final OrderRepository orderRepository;
    private final StockItemRepository stockItemRepository;
    private final OrderEventPublisher orderEventPublisher;
    private final AbandonInFlightPaymentUseCase abandonInFlightPayment;
    private final ResolveCouponRedemptionUseCase resolveCouponRedemption;
    private final Clock clock;

    public ExpireOrderUseCaseImpl(OrderRepository orderRepository,
                                  StockItemRepository stockItemRepository,
                                  OrderEventPublisher orderEventPublisher,
                                  AbandonInFlightPaymentUseCase abandonInFlightPayment,
                                  ResolveCouponRedemptionUseCase resolveCouponRedemption,
                                  Clock clock) {
        this.orderRepository = orderRepository;
        this.stockItemRepository = stockItemRepository;
        this.orderEventPublisher = orderEventPublisher;
        this.abandonInFlightPayment = abandonInFlightPayment;
        this.resolveCouponRedemption = resolveCouponRedemption;
        this.clock = clock;
    }

    @Override
    public boolean execute(com.arqui.order.domain.shared.OrderId orderId) {
        var maybeOrder = orderRepository.findById(orderId);
        if (maybeOrder.isEmpty()) {
            return false;
        }
        Order order = maybeOrder.get();
        // Otra instancia llegó antes, o el pago cayó justo: no-op.
        if (!(order.status() instanceof OrderStatus.PendingPayment)) {
            return false;
        }
        var now = clock.instant();

        order.expire(now); // → EXPIRED; emite OrderExpired (valida que esté vencido)
        releaseReservations(order, now);
        resolveCouponRedemption.release(order.id()); // el cliente recupera su cupón (F4-A5); no-op sin cupón
        orderRepository.save(order);
        orderEventPublisher.publish(order.pullDomainEvents()); // outbox, misma tx (I-10)

        // UC-08 paso 4: intento en vuelo → ABANDONED (frontera order → payment, misma tx física).
        abandonInFlightPayment.execute(orderId);
        log.info("Pedido {} → EXPIRED: reserva de stock y canje liberados", orderId.value());
        return true;
    }

    private void releaseReservations(Order order, Instant now) {
        for (var line : order.physicalLines()) {
            var item = stockItemRepository.findByIdLocking(line.productId()).orElseThrow();
            item.releaseReservation(order.id(), now);
            stockItemRepository.save(item);
        }
    }
}
