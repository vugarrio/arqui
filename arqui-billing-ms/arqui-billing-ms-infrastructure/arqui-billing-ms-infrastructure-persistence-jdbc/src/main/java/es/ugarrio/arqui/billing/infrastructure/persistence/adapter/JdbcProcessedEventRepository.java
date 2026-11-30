package es.ugarrio.arqui.billing.infrastructure.persistence.adapter;

import es.ugarrio.arqui.billing.application.port.out.ProcessedEventRepository;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import java.util.UUID;

/**
 * Dedupe por eventId (I-7): patrón processed_events del monorepo. markProcessed corre en
 * la MISMA transacción que la factura — si la emisión hace rollback, el evento queda sin
 * marcar y la reentrega lo reintenta desde cero.
 */
@Component
public class JdbcProcessedEventRepository implements ProcessedEventRepository {

    private final JdbcClient jdbcClient;

    public JdbcProcessedEventRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    @Override
    public boolean alreadyProcessed(UUID eventId) {
        return jdbcClient.sql("SELECT count(*) FROM processed_events WHERE event_id = :eventId")
                .param("eventId", eventId)
                .query(Long.class)
                .single() > 0;
    }

    @Override
    public void markProcessed(UUID eventId) {
        jdbcClient.sql("INSERT INTO processed_events (event_id, processed_at) VALUES (:eventId, now())")
                .param("eventId", eventId)
                .update();
    }
}
