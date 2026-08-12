package es.ugarrio.arqui.notification.usecase;

/**
 * Caso de uso de la fase 5: cuando un pedido pasa por un hito de estado
 * (OrderShipped/OrderDelivered), el comprador recibe un push web exactamente
 * una vez por evento. Puerta de entrada nueva hacia SendNotificationUseCase —
 * el dominio del micro no cambia (mismo patron que ProcessOrderPaidUseCase).
 */
public interface ProcessOrderStatusUseCase {

    Result process(ProcessOrderStatusCommand command);

    /** Desenlace del procesado, para logging/observabilidad del adapter. */
    enum Result {
        /** Push web generado. Un fallo del canal NO llega aqui: sale como excepcion para que el consumer reintente. */
        PROCESSED,
        /** eventId ya procesado antes: no-op (idempotencia). */
        DUPLICATE
    }
}
