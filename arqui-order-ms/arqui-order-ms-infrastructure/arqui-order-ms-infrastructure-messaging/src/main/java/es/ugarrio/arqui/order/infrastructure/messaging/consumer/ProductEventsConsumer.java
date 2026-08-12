package es.ugarrio.arqui.order.infrastructure.messaging.consumer;

import es.ugarrio.arqui.order.application.port.in.replica.ApplyProductEventUseCase;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/**
 * PRIMER CONSUMER DEL MONOREPO (diseño §4.5) — define el patrón que los demás copiarán.
 * Reparto adapter (infra) ↔ caso de uso (application):
 *
 *   Aquí (infra):  deserializa el envelope, TOLERANCIA DE VERSIÓN (schemaVersion
 *                  desconocida → DLQ) y payload venenoso → DLQ. La DLQ y el retry los
 *                  configura {@code KafkaConsumerConfig} (DefaultErrorHandler + DLT sobre
 *                  arqui.order.dlq.product-events).
 *   ApplyProductEventUseCase (application): idempotencia por eventId (processed_events,
 *                  I-17) y el switch EXHAUSTIVO de mutación de la réplica, en UNA transacción.
 *
 * Orden por producto garantizado por el contrato (key = productId, misma partición): el
 * consumidor no reordena. Si parse o el caso de uso lanzan, el error handler enruta a la
 * DLQ: la réplica del resto del catálogo sigue viva.
 */
@Component
@Slf4j
public class ProductEventsConsumer {

    private final ApplyProductEventUseCase applyProductEventUseCase;

    public ProductEventsConsumer(ApplyProductEventUseCase applyProductEventUseCase) {
        this.applyProductEventUseCase = applyProductEventUseCase;
    }

    @KafkaListener(
            topics = "${order.consumer.product-events.topic:arqui.product.events}",
            groupId = "${order.consumer.product-events.group:order-ms}")
    public void onProductEvent(String message) {
        var event = ProductEventEnvelope.parse(message); // versión/payload inválidos → DLQ
        log.debug("Evento de producto recibido: eventId={}", event.eventId());
        applyProductEventUseCase.execute(event); // idempotente (I-17) + mutación en una tx
    }
}
