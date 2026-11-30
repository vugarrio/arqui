package es.ugarrio.arqui.order.application.port.out.persistence;

import java.util.UUID;

/** Idempotencia como consumidor (I-17): tabla processed_events, PK = event_id. */
public interface ProcessedEventRepository {

    /**
     * Registra el evento si es nuevo, en la MISMA transacción que la mutación que ampara.
     *
     * @return false si ya estaba procesado (reemisión) — el caso de uso no re-aplica nada.
     */
    boolean markProcessedIfNew(UUID eventId, String eventType);
}
