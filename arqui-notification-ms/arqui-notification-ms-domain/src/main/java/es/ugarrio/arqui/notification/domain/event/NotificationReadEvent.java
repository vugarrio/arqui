package es.ugarrio.arqui.notification.domain.event;

import es.ugarrio.arqui.notification.domain.model.NotificationId;

import java.time.Instant;

/**
 * Evento de dominio que se produce cuando un usuario lee una notificacion WEB via SSE.
 */
public record NotificationReadEvent(
        NotificationId id,
        Instant readAt,
        Instant occurredAt) {

    public NotificationReadEvent(NotificationId id, Instant readAt) {
        this(id, readAt, Instant.now());
    }
}
