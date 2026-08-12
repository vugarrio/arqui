package es.ugarrio.arqui.order.application.port.in.replica;

import es.ugarrio.arqui.order.application.replica.command.ProductEventData;

/**
 * UC-11: mantener la réplica local de producto/precio. Lo invoca el consumer Kafka de
 * arqui.product.events (infra) con el comando ya deserializado y normalizado — la
 * deserialización, la tolerancia de versión y la DLQ son del adapter; la idempotencia
 * por eventId (I-17, processed_events) es de ESTE caso de uso, en la misma transacción
 * que la mutación de la réplica.
 */
public interface ApplyProductEventUseCase {

    void execute(ProductEventData event);
}
