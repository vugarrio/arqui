package es.ugarrio.arqui.notification.output;

import java.util.UUID;

/**
 * Puerto de salida: registro de eventos de integracion ya procesados (idempotencia
 * del consumer, patron definido por order-ms — design.md §4.5 de arqui-order-ms).
 *
 * Semantica de entrega asumida (design-fase3 D-F3-4): check → send → mark.
 * SMTP no es transaccional, asi que un crash entre send y mark puede duplicar un
 * email en el reprocesado — ventana asumida; la alternativa (mark → send) pierde
 * emails, que es peor.
 */
public interface ProcessedEventRepository {

    boolean alreadyProcessed(UUID eventId);

    void markProcessed(UUID eventId);
}
