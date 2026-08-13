package es.ugarrio.arqui.order.infrastructure.messaging.outbox;

import es.ugarrio.arqui.order.application.port.out.messaging.OrderEventPublisher;
import es.ugarrio.arqui.order.domain.order.event.OrderDelivered;
import es.ugarrio.arqui.order.domain.order.event.OrderEvent;
import es.ugarrio.arqui.order.domain.order.event.OrderExpired;
import es.ugarrio.arqui.order.domain.order.event.OrderPaid;
import es.ugarrio.arqui.order.domain.order.event.OrderShipped;
import com.github.f4b6a3.uuid.UuidCreator;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Adapter del port {@code OrderEventPublisher}: NO habla con Kafka. Inserta filas en la
 * tabla outbox con el MISMO DataSource/transacción que la transición del pedido (I-10);
 * el {@link OrderOutboxRelay} publica después. El orden de publicación lo da la columna
 * {@code seq}, no el id de la fila.
 */
@Component
public class OutboxOrderEventPublisher implements OrderEventPublisher {

    private static final String INSERT_SQL = """
            INSERT INTO outbox (id, aggregate_type, aggregate_id, event_type, event_schema_version, payload,
                                occurred_on, traceparent)
            VALUES (:id, 'Order', :aggregateId, :eventType, :schemaVersion, :payload::jsonb, :occurredOn,
                    :traceparent::text)
            """;

    private final JdbcClient jdbcClient;

    public OutboxOrderEventPublisher(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    @Override
    public void publish(List<OrderEvent> events) {
        // El traceparent se captura AQUÍ, no en el relay: este es el único punto del recorrido
        // que corre en el hilo de la petición y ve su contexto de traza (OutboxTraceContext).
        String traceparent = OutboxTraceContext.capture();
        for (OrderEvent event : events) {
            var mapped = OrderEventJsonMapper.map(event);
            jdbcClient.sql(INSERT_SQL)
                    .param("id", UuidCreator.getTimeOrderedEpoch())
                    .param("aggregateId", aggregateId(event))
                    .param("eventType", mapped.eventType())
                    .param("schemaVersion", mapped.schemaVersion())
                    .param("payload", mapped.payloadJson())
                    .param("occurredOn", Timestamp.from(occurredOn(event)))
                    .param("traceparent", traceparent)
                    .update();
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
