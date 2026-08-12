package es.ugarrio.arqui.notification.usecase;

import es.ugarrio.arqui.notification.domain.model.Notification;

import java.util.List;

/**
 * Puerto de entrada (driving port) para enviar multiples notificaciones en bloque.
 */
public interface SendBulkNotificationUseCase {

    List<Notification> sendBulk(List<SendNotificationCommand> commands);
}
