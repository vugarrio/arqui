package es.ugarrio.arqui.notification.usecase;

import es.ugarrio.arqui.notification.domain.model.Notification;
import es.ugarrio.arqui.notification.domain.model.NotificationChannel;
import es.ugarrio.arqui.notification.output.EmailSender;
import es.ugarrio.arqui.notification.output.NotificationSaver;
import es.ugarrio.arqui.notification.output.SmsSender;
import es.ugarrio.arqui.notification.output.WebNotification;
import lombok.extern.slf4j.Slf4j;

import java.time.Instant;

/**
 * Implementacion del caso de uso de envio de notificacion individual.
 *
 * Orquesta:
 * 1. Creacion del aggregate Notification en estado Pending
 * 2. Persistencia inicial
 * 3. Dispatch al canal correspondiente (Email, SMS, Web)
 * 4. Actualizacion del estado (Sent/Failed)
 * 5. Persistencia del estado final
 */
@Slf4j
public class SendNotificationUseCaseImpl implements SendNotificationUseCase {

    private final NotificationSaver savePort;
    private final EmailSender emailSenderPort;
    private final SmsSender smsSenderPort;
    private final WebNotification webNotificationPort;

    public SendNotificationUseCaseImpl(NotificationSaver savePort, EmailSender emailSenderPort,
                                       SmsSender smsSenderPort, WebNotification webNotificationPort) {
        this.savePort = savePort;
        this.emailSenderPort = emailSenderPort;
        this.smsSenderPort = smsSenderPort;
        this.webNotificationPort = webNotificationPort;
    }

    @Override
    public Notification send(SendNotificationCommand command) {
        log.info("Iniciando envio de notificacion para usuario {} via canal {}",
                command.userId(), command.channel().channelType());

        Notification notification = Notification.create(
                command.userId(),
                command.channel(),
                command.priority(),
                command.content(),
                command.recipient()
        );

        // Persistir en estado Pending antes de intentar envio
        notification = savePort.save(notification);

        // Dispatch segun canal con pattern matching exhaustivo (Java 25)
        try {
            switch (command.channel()) {
                case NotificationChannel.Email ignored -> emailSenderPort.send(notification);
                case NotificationChannel.Sms ignored   -> smsSenderPort.send(notification);
                case NotificationChannel.Web ignored   -> webNotificationPort.push(notification);
            }
            notification.markAsSent(Instant.now());
            log.info("Notificacion {} enviada con exito", notification.getId());
        } catch (Exception ex) {
            String reason = ex.getMessage() != null ? ex.getMessage() : ex.getClass().getSimpleName();
            notification.markAsFailed(reason);
            log.error("Fallo en envio de notificacion {}: {}", notification.getId(), reason, ex);
        }

        // Persistir estado final (Sent o Failed)
        return savePort.save(notification);
    }
}
