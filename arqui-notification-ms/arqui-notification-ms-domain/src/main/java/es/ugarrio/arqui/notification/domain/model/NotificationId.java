package es.ugarrio.arqui.notification.domain.model;

import com.github.f4b6a3.uuid.UuidCreator;
import java.util.UUID;

/**
 * Value Object que identifica univocamente una Notification.
 * Inmutable por construccion (record). La validacion garantiza
 * que nunca se crea un identificador nulo.
 */
public record NotificationId(UUID id) {

    public NotificationId {
        if (id == null) {
            throw new IllegalArgumentException("NotificationId no puede ser nulo");
        }
    }

    public static NotificationId generate() {
        // UUID v7: time-ordered (48 bits timestamp + random)
        // Inserciones ordenadas en índice B-tree → menos fragmentación que UUID v4
        return new NotificationId(UuidCreator.getTimeOrderedEpoch());
    }

    public static NotificationId of(UUID id) {
        return new NotificationId(id);
    }

    public static NotificationId of(String id) {
        return new NotificationId(UUID.fromString(id));
    }

    @Override
    public String toString() {
        return id.toString();
    }
}
