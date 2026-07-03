package com.empresa.notification.usecase;

import com.empresa.notification.domain.model.Notification;

import java.util.List;

/**
 * Puerto de entrada (driving port) para enviar multiples notificaciones en bloque.
 */
public interface SendBulkNotificationUseCase {

    List<Notification> sendBulk(List<SendNotificationCommand> commands);
}
