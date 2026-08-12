package es.ugarrio.arqui.notification.domain.exception;

import es.ugarrio.arqui.notification.domain.model.NotificationId;

public class NotificationNotFoundException extends DomainException {

    public NotificationNotFoundException(NotificationId id) {
        super("Notificacion no encontrada con id: " + id.id());
    }
}
