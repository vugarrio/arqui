package es.ugarrio.arqui.notification.usecase;

import es.ugarrio.arqui.notification.domain.model.Notification;

/**
 * Puerto de entrada (driving port) para enviar una notificacion individual.
 */
public interface SendNotificationUseCase {

    Notification send(SendNotificationCommand command);
}
