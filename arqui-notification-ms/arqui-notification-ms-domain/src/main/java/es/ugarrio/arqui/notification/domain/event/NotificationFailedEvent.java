package es.ugarrio.arqui.notification.domain.event;

import es.ugarrio.arqui.notification.domain.model.NotificationId;

import java.time.Instant;

/**
 * Evento de dominio que se produce cuando el envio de una notificacion falla.
 */
public record NotificationFailedEvent(
        NotificationId id,
        String reason,
        Instant occurredAt) {

    public NotificationFailedEvent(NotificationId id, String reason) {
        this(id, reason, Instant.now());
    }
}
