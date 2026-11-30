package es.ugarrio.arqui.notification.usecase;

import es.ugarrio.arqui.notification.domain.model.Notification;
import lombok.extern.slf4j.Slf4j;

import java.util.List;

/**
 * Implementacion del caso de uso de envio masivo de notificaciones.
 *
 * Delega cada envio individual a SendNotificationUseCase para reutilizar
 * la logica de despacho por canal y manejo de errores.
 * Los fallos parciales NO abortan el batch: se procesan todos los comandos
 * y se retornan los resultados incluyendo los fallidos.
 */
@Slf4j
public class SendBulkNotificationUseCaseImpl implements SendBulkNotificationUseCase {

    private final SendNotificationUseCase sendNotificationUseCase;

    public SendBulkNotificationUseCaseImpl(SendNotificationUseCase sendNotificationUseCase) {
        this.sendNotificationUseCase = sendNotificationUseCase;
    }

    @Override
    public List<Notification> sendBulk(List<SendNotificationCommand> commands) {
        log.info("Iniciando envio masivo de {} notificaciones", commands.size());

        List<Notification> results = commands.stream()
                .map(command -> {
                    try {
                        return sendNotificationUseCase.send(command);
                    } catch (Exception ex) {
                        log.error("Error inesperado en envio bulk para userId {}: {}",
                                command.userId(), ex.getMessage(), ex);
                        // Re-lanzamos para que el caller decida el comportamiento
                        throw ex;
                    }
                })
                .toList();

        long sent = results.stream()
                .filter(n -> n.getStatus().statusType().equals("SENT"))
                .count();
        long failed = results.size() - sent;

        log.info("Envio masivo completado: {} enviadas, {} fallidas", sent, failed);
        return results;
    }
}
