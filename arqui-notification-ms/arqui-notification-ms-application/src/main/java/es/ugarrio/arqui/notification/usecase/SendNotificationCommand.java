package es.ugarrio.arqui.notification.usecase;

import es.ugarrio.arqui.notification.domain.model.NotificationChannel;
import es.ugarrio.arqui.notification.domain.model.NotificationContent;
import es.ugarrio.arqui.notification.domain.model.NotificationPriority;
import es.ugarrio.arqui.notification.domain.model.RecipientContact;
import es.ugarrio.arqui.notification.domain.model.UserId;

/**
 * Comando de entrada para el caso de uso SendNotification.
 * Inmutable por diseno (record). Se construye en el adaptador REST
 * a partir del DTO generado por OpenAPI.
 */
public record SendNotificationCommand(
        UserId userId,
        NotificationChannel channel,
        NotificationPriority priority,
        NotificationContent content,
        RecipientContact recipient) {

    public SendNotificationCommand {
        if (userId == null) throw new IllegalArgumentException("userId es obligatorio");
        if (channel == null) throw new IllegalArgumentException("channel es obligatorio");
        if (priority == null) throw new IllegalArgumentException("priority es obligatorio");
        if (content == null) throw new IllegalArgumentException("content es obligatorio");
        if (recipient == null) throw new IllegalArgumentException("recipient es obligatorio");
    }
}
