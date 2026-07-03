package com.empresa.notification.domain.exception;

import com.empresa.notification.domain.model.NotificationId;

public class NotificationNotFoundException extends DomainException {

    public NotificationNotFoundException(NotificationId id) {
        super("Notificacion no encontrada con id: " + id.id());
    }
}
