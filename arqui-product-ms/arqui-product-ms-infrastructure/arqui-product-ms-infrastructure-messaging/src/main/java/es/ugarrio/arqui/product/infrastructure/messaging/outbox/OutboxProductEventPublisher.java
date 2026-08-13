package es.ugarrio.arqui.product.infrastructure.messaging.outbox;

import es.ugarrio.arqui.product.application.port.out.messaging.ProductEventPublisher;
import es.ugarrio.arqui.product.domain.event.ProductEvent;
import com.github.f4b6a3.uuid.UuidCreator;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import java.sql.Timestamp;
import java.util.List;

/**
 * Adapter del port {@code ProductEventPublisher}: NO habla con Kafka. Inserta filas en la
 * tabla outbox con el MISMO DataSource/transacción que el save del agregado (la frontera
 * transaccional la pone bootstrap alrededor del caso de uso); el {@link ProductOutboxRelay} publica
 * después. El orden de publicación lo da la columna {@code seq}, no el id de la fila.
 */
@Component
public class OutboxProductEventPublisher implements ProductEventPublisher {

    private static final String INSERT_SQL = """
            INSERT INTO outbox (id, aggregate_type, aggregate_id, event_type, event_schema_version, payload,
                                occurred_on, traceparent)
            VALUES (:id, 'Product', :aggregateId, :eventType, :schemaVersion, :payload::jsonb, :occurredOn,
                    :traceparent::text)
            """;

    private final JdbcClient jdbcClient;

    public OutboxProductEventPublisher(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    @Override
    public void publish(List<ProductEvent> events) {
        // El traceparent se captura AQUÍ, no en el relay: este es el único punto del recorrido
        // que corre en el hilo de la petición y ve su contexto de traza (OutboxTraceContext).
        String traceparent = OutboxTraceContext.capture();
        for (ProductEvent event : events) {
            var mapped = ProductEventJsonMapper.map(event);
            jdbcClient.sql(INSERT_SQL)
                    .param("id", UuidCreator.getTimeOrderedEpoch())
                    .param("aggregateId", event.productId().value())
                    .param("eventType", mapped.eventType())
                    .param("schemaVersion", mapped.schemaVersion())
                    .param("payload", mapped.payloadJson())
                    .param("occurredOn", Timestamp.from(event.occurredOn()))
                    .param("traceparent", traceparent)
                    .update();
        }
    }
}
