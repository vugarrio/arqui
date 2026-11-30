package es.ugarrio.arqui.order.infrastructure.rest.payment;

import es.ugarrio.arqui.order.application.payment.command.StartPaymentCommand;
import es.ugarrio.arqui.order.application.port.in.order.GetOrderUseCase;
import es.ugarrio.arqui.order.application.port.in.payment.StartPaymentUseCase;
import es.ugarrio.arqui.order.domain.shared.OrderId;
import es.ugarrio.arqui.order.infrastructure.rest.model.PaymentStartedResponse;
import org.springframework.stereotype.Component;

import java.util.UUID;

/**
 * Orquesta el arranque de pago para el controller de pedidos SIN filtrar el modelo de pago
 * fuera del módulo: recibe (orderId, userId) y devuelve el DTO ya montado. Vive en el paquete payment (frontera I-18): el OrdersController depende de
 * este handler, nunca de PaymentIntent — así ArchUnit mantiene la frontera.
 */
@Component
public class StartPaymentHandler {

    private final StartPaymentUseCase startPaymentUseCase;
    private final GetOrderUseCase getOrderUseCase;
    private final PaymentAttemptsReader paymentAttemptsReader;

    public StartPaymentHandler(StartPaymentUseCase startPaymentUseCase,
                               GetOrderUseCase getOrderUseCase,
                               PaymentAttemptsReader paymentAttemptsReader) {
        this.startPaymentUseCase = startPaymentUseCase;
        this.getOrderUseCase = getOrderUseCase;
        this.paymentAttemptsReader = paymentAttemptsReader;
    }

    public PaymentStartedResponse start(UUID orderId, UUID userId) {
        var intent = startPaymentUseCase.execute(new StartPaymentCommand(OrderId.of(orderId), userId));
        var order = getOrderUseCase.execute(OrderId.of(orderId), userId);
        return PaymentRestMapper.toPaymentStartedResponse(intent, order,
                paymentAttemptsReader.attemptsUsed(orderId), paymentAttemptsReader.maxAttempts());
    }
}
