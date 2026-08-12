package es.ugarrio.arqui.order.infrastructure.rest.payment;

import es.ugarrio.arqui.order.application.port.out.persistence.PaymentIntentRepository;
import es.ugarrio.arqui.order.domain.shared.OrderId;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.UUID;

/**
 * Lectura del número de intentos de pago de un pedido, para exponer
 * paymentAttemptsUsed/paymentAttemptsMax en la respuesta REST (decisión de negocio 2 del
 * PO: máximo 3 intentos).
 *
 * Vive DENTRO del paquete payment (es.ugarrio.arqui.order.infrastructure.payment): es el ÚNICO
 * sitio fuera del propio módulo payment autorizado a tocar {@code PaymentIntentRepository}
 * (I-18, vigilado por ArchUnit). El controller de pedidos depende de ESTA interfaz, no del
 * modelo de pago — la frontera se respeta.
 */
@Component
public class PaymentAttemptsReader {

    private final PaymentIntentRepository paymentIntentRepository;
    private final int maxAttempts;

    public PaymentAttemptsReader(PaymentIntentRepository paymentIntentRepository,
                                 @Value("${order.payment.max-attempts:3}") int maxAttempts) {
        this.paymentIntentRepository = paymentIntentRepository;
        this.maxAttempts = maxAttempts;
    }

    public int attemptsUsed(UUID orderId) {
        return paymentIntentRepository.countByOrderId(OrderId.of(orderId));
    }

    public int maxAttempts() {
        return maxAttempts;
    }
}
