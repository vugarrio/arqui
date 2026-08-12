package es.ugarrio.arqui.notification.output;

import es.ugarrio.arqui.notification.domain.model.Notification;

/**
 * Puerto de salida (driven port) para persistir notificaciones.
 * La implementacion concreta vive en infra-output-persistence.
 */
public interface NotificationSaver {

    Notification save(Notification notification);
}
