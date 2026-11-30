package es.ugarrio.arqui.order.infrastructure.rest.payment;

import es.ugarrio.arqui.order.domain.order.Order;
import es.ugarrio.arqui.order.domain.payment.PaymentIntent;
import es.ugarrio.arqui.order.domain.payment.PaymentIntentStatus;
import es.ugarrio.arqui.order.infrastructure.rest.model.OrderStatus;
import es.ugarrio.arqui.order.infrastructure.rest.model.PaymentStartedResponse;

import java.time.ZoneOffset;

/**
 * Mapper domain → DTO del arranque de pago. Vive en el paquete {@code rest.payment}: es el
 * ÚNICO punto del adaptador REST autorizado a conocer el modelo de pago
 * (PaymentIntent/PaymentIntentStatus). La frontera I-18 —vigilada por ArchUnit sobre el
 * segmento de paquete {@code ..payment..}— prohíbe que el mapper REST general lo importe.
 */
public final class PaymentRestMapper {

    private PaymentRestMapper() {
    }

    public static PaymentStartedResponse toPaymentStartedResponse(PaymentIntent intent, Order order,
                                                                  int attemptsUsed, int attemptsMax) {
        var response = new PaymentStartedResponse();
        response.setPaymentIntentId(intent.id().value());
        response.setPaymentStatus(paymentStatus(intent.status()));
        response.setOrderStatus(OrderStatus.fromValue(order.status().label()));
        response.setExpiresAt(order.expiresAt() == null ? null : order.expiresAt().atOffset(ZoneOffset.UTC));
        response.setAttemptsUsed(attemptsUsed);
        response.setAttemptsMax(attemptsMax);
        return response;
    }

    private static PaymentStartedResponse.PaymentStatusEnum paymentStatus(PaymentIntentStatus status) {
        return switch (status) {
            case PaymentIntentStatus.Created c -> PaymentStartedResponse.PaymentStatusEnum.CREATED;
            case PaymentIntentStatus.Submitted s -> PaymentStartedResponse.PaymentStatusEnum.SUBMITTED;
            case PaymentIntentStatus.Authorized a -> PaymentStartedResponse.PaymentStatusEnum.AUTHORIZED;
            case PaymentIntentStatus.Rejected r -> PaymentStartedResponse.PaymentStatusEnum.REJECTED;
            // ABANDONED/REFUNDED no ocurren al ARRANCAR un pago; se mapean al estado técnico más cercano.
            case PaymentIntentStatus.Abandoned a -> PaymentStartedResponse.PaymentStatusEnum.REJECTED;
            case PaymentIntentStatus.Refunded r -> PaymentStartedResponse.PaymentStatusEnum.REJECTED;
        };
    }
}
