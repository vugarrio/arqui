package es.ugarrio.arqui.billing.application.port.out;

import java.util.UUID;

/**
 * Dedupe del consumer por eventId (I-7): patrón processed_events del monorepo.
 * markProcessed va en la MISMA transacción que la factura — rollback = evento no marcado.
 */
public interface ProcessedEventRepository {

    boolean alreadyProcessed(UUID eventId);

    void markProcessed(UUID eventId);
}
