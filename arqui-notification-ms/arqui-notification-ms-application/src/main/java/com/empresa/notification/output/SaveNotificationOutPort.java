package com.empresa.notification.output;

import com.empresa.notification.domain.model.Notification;

/**
 * Puerto de salida (driven port) para persistir notificaciones.
 * La implementacion concreta vive en infra-output-persistence.
 */
public interface SaveNotificationOutPort {

    Notification save(Notification notification);
}
