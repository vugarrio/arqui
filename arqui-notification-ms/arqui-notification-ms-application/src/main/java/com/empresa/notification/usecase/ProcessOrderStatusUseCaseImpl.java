package com.empresa.notification.usecase;

import com.empresa.notification.domain.model.NotificationChannel;
import com.empresa.notification.domain.model.NotificationPriority;
import com.empresa.notification.domain.model.NotificationStatus;
import com.empresa.notification.domain.model.RecipientContact;
import com.empresa.notification.domain.model.UserId;
import com.empresa.notification.output.ProcessedEventOutPort;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * Hito de estado del pedido (fase 5): idempotencia → componer → push web → marcar.
 * Sin resolucion de destinatario: el canal Web entrega por userId (no hay email),
 * asi que no depende de UserDirectoryOutPort.
 * Un Failed del canal (p. ej. Redis caido) sale como excepcion SIN marcar el evento:
 * el consumer reintenta con backoff y, agotado, DLQ — misma semantica que OrderPaid.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ProcessOrderStatusUseCaseImpl implements ProcessOrderStatusUseCase {

    private final ProcessedEventOutPort processedEventPort;
    private final SendNotificationUseCase sendNotificationUseCase;

    @Override
    public Result process(ProcessOrderStatusCommand command) {
        if (processedEventPort.alreadyProcessed(command.eventId())) {
            log.info("{} {} ya procesado (pedido {}): no-op",
                    eventName(command.milestone()), command.eventId(), command.orderId());
            return Result.DUPLICATE;
        }

        String userId = command.userId().toString();
        // SendNotificationUseCase persiste la Notification y TRAGA el fallo del canal
        // (la deja FAILED). Aqui un FAILED debe reintentar el consumo: lanzamos SIN
        // marcar el evento — Kafka reintenta/DLQ, y el reintento creara una Notification
        // nueva (la FAILED queda como registro del intento, modelo propio del micro).
        var notification = sendNotificationUseCase.send(new SendNotificationCommand(
                new UserId(command.userId()),
                new NotificationChannel.Web(userId),
                NotificationPriority.NORMAL, // HIGH se reserva al email transaccional de OrderPaid
                OrderStatusWebComposer.compose(command),
                RecipientContact.of(userId)));
        if (notification.getStatus() instanceof NotificationStatus.Failed failed) {
            throw new IllegalStateException("El canal web falló para el pedido "
                    + command.orderId() + ": " + failed.reason());
        }

        processedEventPort.markProcessed(command.eventId());
        log.info("{} {} procesado: push web del pedido {} generado",
                eventName(command.milestone()), command.eventId(), command.orderId());
        return Result.PROCESSED;
    }

    /** Nombre del evento del Published Language (grep consistente con topic/outbox). */
    private static String eventName(ProcessOrderStatusCommand.Milestone milestone) {
        return switch (milestone) {
            case SHIPPED -> "OrderShipped";
            case DELIVERED -> "OrderDelivered";
        };
    }
}
