package com.empresa.notification.usecase;

import com.empresa.notification.domain.model.Notification;

/**
 * Puerto de entrada (driving port) para enviar una notificacion individual.
 */
public interface SendNotificationUseCase {

    Notification send(SendNotificationCommand command);
}
