package es.ugarrio.arqui.notification.domain.model;

import java.util.UUID;

/**
 * Value Object que referencia al usuario destinatario de la notificacion.
 * Pertenece al dominio de Notification como referencia externa (no aggregate root).
 */
public record UserId(UUID id) {

    public UserId {
        if (id == null) {
            throw new IllegalArgumentException("UserId no puede ser nulo");
        }
    }

    public static UserId of(UUID id) {
        return new UserId(id);
    }

    public static UserId of(String id) {
        return new UserId(UUID.fromString(id));
    }

    @Override
    public String toString() {
        return id.toString();
    }
}
