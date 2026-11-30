package es.ugarrio.arqui.notification.messaging.consumer;

import es.ugarrio.arqui.notification.usecase.ProcessOrderPaidUseCase;
import es.ugarrio.arqui.notification.usecase.ProcessOrderStatusUseCase;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/**
 * Consumer de arqui.order.events (fases 3 y 5) — segundo consumer del monorepo, copia el
 * patron que definio order-ms (su design.md §4.5):
 *
 *   Aqui (infra):  deserializa el envelope y enruta por eventType; OrderExpired y otros
 *                  tipos se ignoran con ack (no nos incumben, no son error);
 *                  schemaVersion desconocida o payload malformado → excepcion → DLQ
 *                  (KafkaConsumerConfig).
 *   ProcessOrderPaidUseCase (application): idempotencia por eventId (processed_events),
 *                  resolucion del destinatario, composicion y envio del email (+ push
 *                  web best-effort).
 *   ProcessOrderStatusUseCase (application): OrderShipped/OrderDelivered → push web
 *                  al comprador, idempotente por eventId.
 *
 * Fallos transitorios (user-ms caido, SMTP caido) salen del caso de uso como excepcion:
 * el DefaultErrorHandler reintenta con backoff y, agotado, DLQ — reprocesar la DLQ
 * reenvia la notificacion (el evento nunca se pierde). Redis caido solo sigue esa ruta
 * en Shipped/Delivered, donde el push ES la notificacion; en OrderPaid el push web es
 * best-effort tras el email (ProcessOrderPaidUseCaseImpl lo traga con warn y marca
 * procesado): el push en vivo se pierde y lo repone el catch-up del canal web al
 * reconectar el cliente.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class OrderEventsConsumer {

    private final ProcessOrderPaidUseCase processOrderPaidUseCase;
    private final ProcessOrderStatusUseCase processOrderStatusUseCase;

    @KafkaListener(
            topics = "${notification.order-events.topic:arqui.order.events}",
            groupId = "${notification.order-events.group:notification-ms}")
    public void onOrderEvent(String message) {
        var paid = OrderPaidEnvelope.parse(message);
        if (paid.isPresent()) {
            var result = processOrderPaidUseCase.process(paid.get());
            log.debug("OrderPaid {} → {}", paid.get().eventId(), result);
            return;
        }
        OrderStatusEnvelope.parse(message).ifPresentOrElse(
                command -> {
                    var result = processOrderStatusUseCase.process(command);
                    log.debug("{} {} → {}", command.milestone(), command.eventId(), result);
                },
                () -> log.debug("Evento de pedido de otro tipo: ignorado (fase 5 procesa Paid/Shipped/Delivered)"));
    }
}
