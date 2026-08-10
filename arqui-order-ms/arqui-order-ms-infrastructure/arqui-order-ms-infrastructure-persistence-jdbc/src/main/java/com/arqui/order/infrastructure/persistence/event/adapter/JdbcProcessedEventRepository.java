package com.arqui.order.infrastructure.persistence.event.adapter;

import com.arqui.order.application.port.out.persistence.ProcessedEventRepository;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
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

    private final NamedParameterJdbcTemplate jdbcTemplate;

    public JdbcProcessedEventRepository(NamedParameterJdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public boolean markProcessedIfNew(UUID eventId, String eventType) {
        int inserted = jdbcTemplate.update(INSERT_SQL, new MapSqlParameterSource()
                .addValue("eventId", eventId)
                .addValue("eventType", eventType)
                .addValue("processedAt", java.sql.Timestamp.from(Instant.now())));
        return inserted > 0;
    }
}
