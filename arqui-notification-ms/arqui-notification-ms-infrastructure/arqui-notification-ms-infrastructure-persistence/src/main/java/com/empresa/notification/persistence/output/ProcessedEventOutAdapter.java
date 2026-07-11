package com.empresa.notification.persistence.output;

import com.empresa.notification.output.ProcessedEventOutPort;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.UUID;

/**
 * Adaptador de idempotencia del consumer (tabla processed_events, patron order-ms).
 * SQL directo: una tabla de dos columnas no justifica entidad+repository+mapper.
 * ON CONFLICT DO NOTHING hace inocua la carrera de dos consumidores del mismo evento.
 */
@Component
@RequiredArgsConstructor
public class ProcessedEventOutAdapter implements ProcessedEventOutPort {

    private final NamedParameterJdbcTemplate jdbcTemplate;

    @Override
    public boolean alreadyProcessed(UUID eventId) {
        Boolean exists = jdbcTemplate.queryForObject(
                "SELECT EXISTS(SELECT 1 FROM processed_events WHERE event_id = :id)",
                new MapSqlParameterSource("id", eventId), Boolean.class);
        return Boolean.TRUE.equals(exists);
    }

    @Override
    public void markProcessed(UUID eventId) {
        jdbcTemplate.update(
                "INSERT INTO processed_events (event_id, processed_at) VALUES (:id, now()) ON CONFLICT DO NOTHING",
                new MapSqlParameterSource("id", eventId));
    }
}
