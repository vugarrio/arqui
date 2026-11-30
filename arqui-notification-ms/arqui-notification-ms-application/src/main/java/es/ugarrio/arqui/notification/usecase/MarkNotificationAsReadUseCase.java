package es.ugarrio.arqui.notification.usecase;

import es.ugarrio.arqui.notification.domain.model.Notification;
import es.ugarrio.arqui.notification.domain.model.NotificationId;

/**
 * Puerto de entrada para marcar una notificacion WEB como leida.
 */
public interface MarkNotificationAsReadUseCase {

    Notification markAsRead(NotificationId id);
}
