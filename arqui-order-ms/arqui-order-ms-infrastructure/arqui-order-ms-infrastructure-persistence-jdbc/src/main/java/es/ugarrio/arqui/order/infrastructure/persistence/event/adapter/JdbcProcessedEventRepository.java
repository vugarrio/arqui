package es.ugarrio.arqui.order.infrastructure.persistence.event.adapter;

import es.ugarrio.arqui.order.application.port.out.persistence.ProcessedEventRepository;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.UUID;

/**
 * Idempotencia como consumidor (I-17): processed_events con PK = event_id. El INSERT con
 * ON CONFLICT DO NOTHING es atómico dentro de la transacción del caso de uso — si devuelve
 * 0 filas, el evento ya estaba procesado (reemisión) y el caso de uso hace no-op total.
 */
@Repository
public class JdbcProcessedEventRepository implements ProcessedEventRepository {

    private static final String INSERT_SQL = """
            INSERT INTO processed_events (event_id, event_type, processed_at)
            VALUES (:eventId, :eventType, :processedAt)
            ON CONFLICT (event_id) DO NOTHING
            """;

    private final JdbcClient jdbcClient;

    public JdbcProcessedEventRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    @Override
    public boolean markProcessedIfNew(UUID eventId, String eventType) {
        int inserted = jdbcClient.sql(INSERT_SQL)
                .param("eventId", eventId)
                .param("eventType", eventType)
                .param("processedAt", java.sql.Timestamp.from(Instant.now()))
                .update();
        return inserted > 0;
    }
}
