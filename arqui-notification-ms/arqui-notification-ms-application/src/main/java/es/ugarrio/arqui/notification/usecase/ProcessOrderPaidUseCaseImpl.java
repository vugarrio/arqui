package es.ugarrio.arqui.notification.usecase;

import es.ugarrio.arqui.notification.domain.model.NotificationChannel;
import es.ugarrio.arqui.notification.domain.model.NotificationPriority;
import es.ugarrio.arqui.notification.domain.model.NotificationStatus;
import es.ugarrio.arqui.notification.domain.model.RecipientContact;
import es.ugarrio.arqui.notification.domain.model.UserId;
import es.ugarrio.arqui.notification.output.ProcessedEventRepository;
import es.ugarrio.arqui.notification.output.UserDirectory;
import lombok.extern.slf4j.Slf4j;

/**
 * Orquestacion de la fase 3 (design-fase3 D-F3-4):
 * idempotencia → resolver destinatario → componer → enviar (caso de uso existente) → marcar.
 * La fase 5 añade, tras el email OK, un push web best-effort de confirmacion
 * ({@link #sendWebPushBestEffort}).
 *
 * Fallos transitorios (user-ms caido, SMTP caido) salen como excepcion SIN marcar el
 * evento: el consumer de Kafka reintenta con backoff y, agotado, DLQ — reprocesar la
 * DLQ reenvia el email. El "usuario inexistente" NO es transitorio: se marca procesado
 * (reintentarlo no hara aparecer al usuario).
 */
@Slf4j
public class ProcessOrderPaidUseCaseImpl implements ProcessOrderPaidUseCase {

    private final ProcessedEventRepository processedEventPort;
    private final UserDirectory userDirectoryPort;
    private final SendNotificationUseCase sendNotificationUseCase;

    public ProcessOrderPaidUseCaseImpl(ProcessedEventRepository processedEventPort,
                                       UserDirectory userDirectoryPort,
                                       SendNotificationUseCase sendNotificationUseCase) {
        this.processedEventPort = processedEventPort;
        this.userDirectoryPort = userDirectoryPort;
        this.sendNotificationUseCase = sendNotificationUseCase;
    }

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

        sendWebPushBestEffort(command, userId);

        processedEventPort.markProcessed(command.eventId());
        log.info("OrderPaid {} procesado: email de confirmacion del pedido {} enviado y push web generado",
                command.eventId(), command.orderId());
        return Result.PROCESSED;
    }

    /**
     * Push web best-effort (fase 5): el email es el canal critico y YA salio — un fallo
     * aqui no debe reintentar el consumo (reintentar duplicaria el email). Si el usuario
     * no esta conectado, la notificacion queda persistida y la entrega el catch-up al
     * reconectar. SendNotificationUseCaseImpl traga las excepciones del canal (deja la
     * Notification FAILED), pero un fallo de persistencia SI propaga: el catch cubre
     * tambien ese caso.
     */
    private void sendWebPushBestEffort(ProcessOrderPaidCommand command, UserId userId) {
        try {
            var webNotification = sendNotificationUseCase.send(new SendNotificationCommand(
                    userId,
                    new NotificationChannel.Web(command.userId().toString()),
                    NotificationPriority.NORMAL, // HIGH se reserva al email transaccional
                    OrderPaidWebComposer.compose(command),
                    RecipientContact.of(command.userId().toString())));
            if (webNotification.getStatus() instanceof NotificationStatus.Failed failed) {
                log.warn("OrderPaid {}: canal web FAILED en el push (no bloquea): {}",
                        command.eventId(), failed.reason());
            }
        } catch (RuntimeException ex) {
            log.warn("OrderPaid {}: excepción enviando el push web (no bloquea): {}",
                    command.eventId(), ex.getMessage(), ex);
        }
    }
}
