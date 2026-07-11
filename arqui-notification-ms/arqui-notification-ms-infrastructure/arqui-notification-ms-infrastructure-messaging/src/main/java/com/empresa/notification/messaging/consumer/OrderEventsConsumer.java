package com.empresa.notification.messaging.consumer;

import com.empresa.notification.usecase.ProcessOrderPaidUseCase;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/**
 * Consumer de arqui.order.events (fase 3) — segundo consumer del monorepo, copia el
 * patron que definio order-ms (su design.md §4.5):
 *
 *   Aqui (infra):  deserializa el envelope; OrderExpired y otros tipos se ignoran con
 *                  ack (no nos incumben, no son error); schemaVersion desconocida o
 *                  payload malformado → excepcion → DLQ (KafkaConsumerConfig).
 *   ProcessOrderPaidUseCase (application): idempotencia por eventId (processed_events),
 *                  resolucion del destinatario, composicion y envio del email.
 *
 * Fallos transitorios (user-ms caido, SMTP caido) salen del caso de uso como excepcion:
 * el DefaultErrorHandler reintenta con backoff y, agotado, DLQ — reprocesar la DLQ
 * reenvia el email (el evento nunca se pierde).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class OrderEventsConsumer {

    private final ProcessOrderPaidUseCase processOrderPaidUseCase;

    @KafkaListener(
            topics = "${notification.order-events.topic:arqui.order.events}",
            groupId = "${notification.order-events.group:notification-ms}")
    public void onOrderEvent(String message) {
        OrderPaidEnvelope.parse(message).ifPresentOrElse(
                command -> {
                    var result = processOrderPaidUseCase.process(command);
                    log.debug("OrderPaid {} → {}", command.eventId(), result);
                },
                () -> log.debug("Evento de pedido de otro tipo: ignorado (fase 3 solo procesa OrderPaid)"));
    }
}
