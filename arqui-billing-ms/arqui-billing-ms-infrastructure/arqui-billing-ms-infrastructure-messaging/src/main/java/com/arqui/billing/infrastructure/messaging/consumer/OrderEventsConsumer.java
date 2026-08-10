package com.arqui.billing.infrastructure.messaging.consumer;

import com.arqui.billing.application.port.in.IssueInvoiceUseCase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/**
 * Consumer de arqui.order.events (fase 4) — tercer consumer del monorepo, calca el
 * patrón de notification-ms fase 3 (design.md D-3):
 *
 *   Aquí (infra): deserializa el envelope; OrderExpired y otros tipos se ignoran con
 *                 ack (no nos incumben, no son error); schemaVersion desconocida o
 *                 payload malformado → excepción → DLQ (KafkaConsumerConfig).
 *   IssueInvoiceUseCase (application): dedupe por eventId (I-7) + defensa por orderId
 *                 (I-2) + numeración + emisión, todo en UNA transacción (bootstrap).
 *
 * Fallos transitorios (BD caída) salen del use case como excepción: el
 * DefaultErrorHandler reintenta con backoff y, agotado, DLQ — reprocesar la DLQ vuelve
 * a intentar la emisión (el evento nunca se pierde y el dedupe evita duplicados).
 */
@Component
public class OrderEventsConsumer {

    private static final Logger log = LoggerFactory.getLogger(OrderEventsConsumer.class);

    private final IssueInvoiceUseCase issueInvoiceUseCase;

    public OrderEventsConsumer(IssueInvoiceUseCase issueInvoiceUseCase) {
        this.issueInvoiceUseCase = issueInvoiceUseCase;
    }

    @KafkaListener(
            topics = "${billing.order-events.topic:arqui.order.events}",
            groupId = "${billing.order-events.group:billing-ms}")
    public void onOrderEvent(String message) {
        OrderPaidEnvelope.parse(message).ifPresentOrElse(
                command -> {
                    var result = issueInvoiceUseCase.execute(command);
                    log.debug("OrderPaid {} → {}", command.eventId(), result);
                },
                () -> log.debug("Evento de pedido de otro tipo: ignorado (billing solo factura OrderPaid)"));
    }
}
