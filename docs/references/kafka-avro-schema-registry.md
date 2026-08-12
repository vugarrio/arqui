---
description: Gestión de eventos asíncronos y contratos en Kafka
---

# Kafka y Outbox Pattern (ARCH-21)

Esta skill define la integración estándar con brokers de mensajería (Kafka preferente) para comunicación asíncrona entre dominios.

## 1. Consistencia Eventual y The Outbox Pattern
En arquitecturas de microservicios, NUNCA expongas un endpoint REST que guarde en BD (Postgres) y lance a continuación un evento a Kafka de forma directa sin garantías (Dual-Write problem).
Si Postgres confirma el `COMMIT` pero el envío a Kafka falla, el estado queda inconsistente.

### Solución: Outbox Pattern
1.  En la MISMA transacción de base de datos donde se persiste la Entidad, se persiste un registro en una tabla `OUTBOX_EVENT`.
2.  Un proceso asíncrono (ej. Debezium, o un scheduler interno polleando la tabla) lee los mensajes de `OUTBOX_EVENT` y los envía a Kafka.

## 2. Contratos de Eventos de Dominio (Contract First)
Los mensajes que viajan por Kafka NO deben ser los DTOs internos del dominio serializados a JSON.
Deben establecerse contratos formales usando tecnologías como **Avro** (junto con un Schema Registry) o **Protobuf**.

### Ejemplo de Contrato (Avro - schema.avsc)
Debe residir en una carpeta común (ej. `src/main/resources/avro/`) para generar código durante la compilación.

```json
{
  "namespace": "es.ugarrio.arqui.servicio.infrastructure.adapter.out.messaging.event",
  "type": "record",
  "name": "OrderCreatedAvroEvent",
  "fields": [
    {"name": "eventId", "type": "string"},
    {"name": "orderId", "type": "string"},
    {"name": "customerId", "type": "string"},
    {"name": "totalAmount", "type": "string"}, // Evitar double/float para importes
    {"name": "currency", "type": "string"},
    {"name": "timestamp", "type": {"type": "long", "logicalType": "timestamp-millis"}}
  ]
}
```

## 3. Topología de Tópicos
Los nombres de los tópicos deben ser descriptivos:
`<entorno>.<dominio>.<entidad>.<accion>`

*   `prod.orders.order.created`
*   `dev.payments.transaction.failed`

## 4. Idempotencia en Consumo
El `infrastructure/adapter/in/messaging` (el Kafka Consumer) DEBE ser idempotente. Kafka garantiza "Al menos una vez" (At-least-once delivery). Si se recibe el mismo `eventId` dos veces, el sistema no debe fallar ni corromper datos.

```java
@Component
@RequiredArgsConstructor
@Slf4j
public class OrderEventConsumer {

    private final ProcessOrderUseCase processOrderUseCase;
    private final IdempotencyRepository idempotencyRepository; // Ej. Redis o DB

    @KafkaListener(topics = "prod.orders.order.created", groupId = "shipping-service")
    public void onOrderCreated(ConsumerRecord<String, OrderCreatedAvroEvent> record) {
        String eventId = record.value().getEventId();
        
        if (idempotencyRepository.isProcessed(eventId)) {
            log.info("Evento {} ya procesado, omitiendo", eventId);
            return;
        }

        // Ejecutar UseCase
        processOrderUseCase.execute(new ProcessOrderCommand(/* mapeo */));
        
        idempotencyRepository.markAsProcessed(eventId);
    }
}
```
