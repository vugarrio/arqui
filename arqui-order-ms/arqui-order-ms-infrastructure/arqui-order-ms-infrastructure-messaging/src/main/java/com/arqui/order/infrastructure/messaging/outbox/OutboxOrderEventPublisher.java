package com.arqui.order.infrastructure.messaging.outbox;

import com.arqui.order.application.port.out.messaging.OrderEventPublisher;
import com.arqui.order.domain.order.event.OrderDelivered;
import com.arqui.order.domain.order.event.OrderEvent;
import com.arqui.order.domain.order.event.OrderExpired;
import com.arqui.order.domain.order.event.OrderPaid;
import com.arqui.order.domain.order.event.OrderShipped;
import com.github.f4b6a3.uuid.UuidCreator;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Adapter del port {@code OrderEventPublisher}: NO habla con Kafka. Inserta filas en la
 * tabla outbox con el MISMO DataSource/transacción que la transición del pedido (I-10);
 * el {@link OrderOutboxRelay} publica después. El orden de publicación lo da la columna
 * {@code seq}, no el id de la fila (espejo de product-ms).
 */
@Component
public class OutboxOrderEventPublisher implements OrderEventPublisher {

    private static final String INSERT_SQL = """
            INSERT INTO outbox (id, aggregate_type, aggregate_id, event_type, event_schema_version, payload, occurred_on)
            VALUES (:id, 'Order', :aggregateId, :eventType, :schemaVersion, :payload::jsonb, :occurredOn)
            """;

    private final NamedParameterJdbcTemplate jdbcTemplate;

    public OutboxOrderEventPublisher(NamedParameterJdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public void publish(List<OrderEvent> events) {
        for (OrderEvent event : events) {
            var mapped = OrderEventJsonMapper.map(event);
            var params = new MapSqlParameterSource()
                    .addValue("id", UuidCreator.getTimeOrderedEpoch())
                    .addValue("aggregateId", aggregateId(event))
                    .addValue("eventType", mapped.eventType())
                    .addValue("schemaVersion", mapped.schemaVersion())
                    .addValue("payload", mapped.payloadJson())
                    .addValue("occurredOn", Timestamp.from(occurredOn(event)));
            jdbcTemplate.update(INSERT_SQL, params);
        }
    }

    private static UUID aggregateId(OrderEvent event) {
        return switch (event) {
            case OrderPaid e -> e.orderId().value();
            case OrderExpired e -> e.orderId().value();
            case OrderShipped e -> e.orderId().value();
            case OrderDelivered e -> e.orderId().value();
        };
    }

    private static Instant occurredOn(OrderEvent event) {
        return switch (event) {
            case OrderPaid e -> e.paidAt();
            case OrderExpired e -> e.expiredAt();
            case OrderShipped e -> e.shippedAt();
            case OrderDelivered e -> e.deliveredAt();
        };
    }
}
