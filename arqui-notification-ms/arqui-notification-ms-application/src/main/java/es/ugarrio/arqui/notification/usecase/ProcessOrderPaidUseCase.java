package es.ugarrio.arqui.notification.usecase;

/**
 * Caso de uso de la fase 3: cuando un pedido queda pagado, el comprador recibe su
 * email de confirmacion (con sus descargas digitales) exactamente una vez por pedido.
 *
 * Puerta de entrada nueva hacia SendNotificationUseCase — el dominio del micro no
 * cambia (analysis-fase3 §5).
 */
public interface ProcessOrderPaidUseCase {

    Result process(ProcessOrderPaidCommand command);

    /** Desenlace del procesado, para logging/observabilidad del adapter. */
    enum Result {
        /** Email enviado (SENT). Un fallo del canal NO llega aqui: sale como excepcion para que el consumer reintente. */
        PROCESSED,
        /** eventId ya procesado antes: no-op (idempotencia). */
        DUPLICATE,
        /** El usuario ya no existe en user-ms: no-entregable definitivo, se marca procesado. */
        RECIPIENT_UNKNOWN
    }
}
