package es.ugarrio.arqui.notification.persistence.output;

import es.ugarrio.arqui.notification.output.ProcessedEventRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import java.util.UUID;

/**
 * Adaptador de idempotencia del consumer (tabla processed_events, patron order-ms).
 * SQL directo: una tabla de dos columnas no justifica entidad+repository+mapper.
 * ON CONFLICT DO NOTHING hace inocua la carrera de dos consumidores del mismo evento.
 */
@Component
@RequiredArgsConstructor
public class JdbcProcessedEventRepository implements ProcessedEventRepository {

    private final JdbcClient jdbcClient;

    @Override
    public boolean alreadyProcessed(UUID eventId) {
        Boolean exists = jdbcClient.sql("SELECT EXISTS(SELECT 1 FROM processed_events WHERE event_id = :id)")
                .param("id", eventId)
                .query(Boolean.class)
                .single();
        return Boolean.TRUE.equals(exists);
    }

    @Override
    public void markProcessed(UUID eventId) {
        jdbcClient.sql("INSERT INTO processed_events (event_id, processed_at) VALUES (:id, now()) ON CONFLICT DO NOTHING")
                .param("id", eventId)
                .update();
    }
}
