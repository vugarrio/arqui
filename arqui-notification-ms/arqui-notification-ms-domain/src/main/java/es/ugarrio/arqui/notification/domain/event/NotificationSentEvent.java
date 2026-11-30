package es.ugarrio.arqui.notification.domain.event;

import es.ugarrio.arqui.notification.domain.model.NotificationChannel;
import es.ugarrio.arqui.notification.domain.model.NotificationId;
import es.ugarrio.arqui.notification.domain.model.UserId;

import java.time.Instant;

/**
 * Evento de dominio que se produce cuando una notificacion es enviada con exito.
 * Puede ser publicado hacia otros bounded contexts (via Kafka/eventos de aplicacion).
 */
public record NotificationSentEvent(
        NotificationId id,
        UserId userId,
        NotificationChannel channel,
        Instant sentAt,
        Instant occurredAt) {

    public NotificationSentEvent(NotificationId id, UserId userId, NotificationChannel channel, Instant sentAt) {
        this(id, userId, channel, sentAt, Instant.now());
    }
}
