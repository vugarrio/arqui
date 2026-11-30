package es.ugarrio.arqui.product.application.port.out.messaging;

import es.ugarrio.arqui.product.domain.event.ProductEvent;

import java.util.List;

/**
 * Port out de publicación de eventos de dominio. El adapter (OutboxProductEventPublisher,
 * infrastructure) NO habla con Kafka: escribe filas en la tabla outbox dentro de la MISMA
 * transacción que el save del agregado; un relay las publica después (patrón Outbox, driver).
 */
public interface ProductEventPublisher {

    void publish(List<ProductEvent> events);
}
