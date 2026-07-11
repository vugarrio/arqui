package com.empresa.notification.usecase;

import com.empresa.notification.domain.model.NotificationChannel;
import com.empresa.notification.domain.model.NotificationPriority;
import com.empresa.notification.domain.model.NotificationStatus;
import com.empresa.notification.domain.model.UserId;
import com.empresa.notification.output.ProcessedEventOutPort;
import com.empresa.notification.output.UserDirectoryOutPort;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * Orquestacion de la fase 3 (design-fase3 D-F3-4):
 * idempotencia → resolver destinatario → componer → enviar (caso de uso existente) → marcar.
 *
 * Fallos transitorios (user-ms caido, SMTP caido) salen como excepcion SIN marcar el
 * evento: el consumer de Kafka reintenta con backoff y, agotado, DLQ — reprocesar la
 * DLQ reenvia el email. El "usuario inexistente" NO es transitorio: se marca procesado
 * (reintentarlo no hara aparecer al usuario).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ProcessOrderPaidUseCaseImpl implements ProcessOrderPaidUseCase {

    private final ProcessedEventOutPort processedEventPort;
    private final UserDirectoryOutPort userDirectoryPort;
    private final SendNotificationUseCase sendNotificationUseCase;

    @Override
    public Result process(ProcessOrderPaidCommand command) {
        if (processedEventPort.alreadyProcessed(command.eventId())) {
            log.info("OrderPaid {} ya procesado (pedido {}): no-op", command.eventId(), command.orderId());
            return Result.DUPLICATE;
        }

        var userId = new UserId(command.userId());
        var maybeContact = userDirectoryPort.emailOf(userId);
        if (maybeContact.isEmpty()) {
            log.warn("OrderPaid {}: el usuario {} no existe en user-ms — no-entregable definitivo",
                    command.eventId(), command.userId());
            processedEventPort.markProcessed(command.eventId());
            return Result.RECIPIENT_UNKNOWN;
        }

        var contact = maybeContact.get();
        var content = OrderPaidEmailComposer.compose(command);
        // SendNotificationUseCase persiste la Notification y TRAGA el fallo del canal
        // (la deja FAILED). Aqui un FAILED debe reintentar el consumo: lanzamos SIN
        // marcar el evento — Kafka reintenta/DLQ, y el reintento creara una Notification
        // nueva (la FAILED queda como registro del intento, modelo propio del micro).
        var notification = sendNotificationUseCase.send(new SendNotificationCommand(
                userId,
                new NotificationChannel.Email(contact.value()),
                NotificationPriority.HIGH,
                content,
                contact));
        if (notification.getStatus() instanceof NotificationStatus.Failed failed) {
            throw new IllegalStateException("El canal email fallo para el pedido "
                    + command.orderId() + ": " + failed.reason());
        }

        processedEventPort.markProcessed(command.eventId());
        log.info("OrderPaid {} procesado: email de confirmacion del pedido {} enviado",
                command.eventId(), command.orderId());
        return Result.PROCESSED;
    }
}
