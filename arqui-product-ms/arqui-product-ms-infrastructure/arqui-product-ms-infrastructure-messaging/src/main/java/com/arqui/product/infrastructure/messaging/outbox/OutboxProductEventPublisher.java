package com.arqui.product.infrastructure.messaging.outbox;

import com.arqui.product.application.port.out.messaging.ProductEventPublisher;
import com.arqui.product.domain.event.ProductEvent;
import com.github.f4b6a3.uuid.UuidCreator;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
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
            INSERT INTO outbox (id, aggregate_type, aggregate_id, event_type, event_schema_version, payload, occurred_on)
            VALUES (:id, 'Product', :aggregateId, :eventType, :schemaVersion, :payload::jsonb, :occurredOn)
            """;

    private final NamedParameterJdbcTemplate jdbcTemplate;

    public OutboxProductEventPublisher(NamedParameterJdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public void publish(List<ProductEvent> events) {
        for (ProductEvent event : events) {
            var mapped = ProductEventJsonMapper.map(event);
            var params = new MapSqlParameterSource()
                    .addValue("id", UuidCreator.getTimeOrderedEpoch())
                    .addValue("aggregateId", event.productId().value())
                    .addValue("eventType", mapped.eventType())
                    .addValue("schemaVersion", mapped.schemaVersion())
                    .addValue("payload", mapped.payloadJson())
                    .addValue("occurredOn", Timestamp.from(event.occurredOn()));
            jdbcTemplate.update(INSERT_SQL, params);
        }
    }
}
