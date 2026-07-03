package com.empresa.notification.usecase;

import com.empresa.notification.domain.model.Notification;
import com.empresa.notification.domain.model.NotificationId;

/**
 * Puerto de entrada para marcar una notificacion WEB como leida.
 */
public interface MarkNotificationAsReadUseCase {

    Notification markAsRead(NotificationId id);
}
