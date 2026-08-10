package com.arqui.product.infrastructure.messaging.outbox;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/**
 * Relay del patrón Outbox: poller single-threaded (scheduler por defecto de Boot) que lee
 * las filas pendientes en orden de publicación (columna monotónica {@code seq}: ni el id ni
 * una fecha ordenan de forma fiable, ver §7.1 del doc de convenciones), publica en Kafka con
 * key = productId (misma partición → orden por agregado) y marca published_at TRAS el ack
 * del broker (send().get()). Semántica at-least-once: si el proceso cae entre el ack y el
 * UPDATE, la fila se re-publica — los consumidores son idempotentes por driver.
 *
 * Ante un fallo se corta el lote SIN saltar filas: publicar la siguiente rompería el
 * orden por producto que garantiza el diseño.
 */
@Component
public class ProductOutboxRelay {

    private static final Logger log = LoggerFactory.getLogger(ProductOutboxRelay.class);

    private static final String PENDING_SQL = """
            SELECT id, aggregate_id, event_type, event_schema_version, payload, occurred_on
            FROM outbox
            WHERE published_at IS NULL
            ORDER BY seq
            LIMIT :batchSize
            """;

    private static final String MARK_PUBLISHED_SQL =
            "UPDATE outbox SET published_at = :publishedAt WHERE id = :id";

    /** Fila pendiente de la outbox (lectura del relay). */
    record PendingEvent(UUID id, UUID aggregateId, String eventType, int schemaVersion,
                        String payload, Instant occurredOn) {
    }

    private final NamedParameterJdbcTemplate jdbcTemplate;
    private final KafkaTemplate<String, String> kafkaTemplate;
    private final String topic;
    private final int batchSize;

    public ProductOutboxRelay(NamedParameterJdbcTemplate jdbcTemplate,
                       KafkaTemplate<String, String> kafkaTemplate,
                       @Value("${product.events.topic}") String topic,
                       @Value("${product.outbox.batch-size:50}") int batchSize) {
        this.jdbcTemplate = jdbcTemplate;
        this.kafkaTemplate = kafkaTemplate;
        this.topic = topic;
        this.batchSize = batchSize;
    }

    @Scheduled(fixedDelayString = "${product.outbox.relay-delay-ms:1000}")
    public void relayPending() {
        List<PendingEvent> pending = jdbcTemplate.query(PENDING_SQL,
                new MapSqlParameterSource("batchSize", batchSize),
                (rs, _) -> new PendingEvent(
                        rs.getObject("id", UUID.class),
                        rs.getObject("aggregate_id", UUID.class),
                        rs.getString("event_type"),
                        rs.getInt("event_schema_version"),
                        rs.getString("payload"),
                        rs.getTimestamp("occurred_on").toInstant()));

        for (PendingEvent event : pending) {
            // eventId del envelope = id de la fila (UUID v7): estable ante re-publicaciones,
            // los consumidores pueden deduplicar por él (at-least-once).
            var message = ProductEventJsonMapper.envelope(event.id(), event.eventType(),
                    event.schemaVersion(), event.occurredOn(), event.aggregateId(), event.payload());
            try {
                kafkaTemplate.send(topic, event.aggregateId().toString(), message)
                        .get(10, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                log.warn("Relay de outbox interrumpido; se reintentará en el siguiente ciclo");
                return;
            } catch (Exception e) {
                log.error("Fallo publicando el evento {} ({}) en '{}'; se corta el lote para preservar el orden",
                        event.id(), event.eventType(), topic, e);
                return;
            }
            jdbcTemplate.update(MARK_PUBLISHED_SQL, new MapSqlParameterSource()
                    .addValue("publishedAt", Timestamp.from(Instant.now()))
                    .addValue("id", event.id()));
            log.debug("Evento {} ({}) publicado en '{}' con key {}",
                    event.id(), event.eventType(), topic, event.aggregateId());
        }
    }
}
