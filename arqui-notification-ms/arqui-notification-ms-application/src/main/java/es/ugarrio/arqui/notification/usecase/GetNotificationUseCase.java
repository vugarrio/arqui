package es.ugarrio.arqui.notification.usecase;

import es.ugarrio.arqui.notification.domain.model.Notification;
import es.ugarrio.arqui.notification.domain.model.NotificationId;

import java.util.Optional;

/**
 * Puerto de entrada para obtener una notificacion por su identificador.
 */
public interface GetNotificationUseCase {

    Optional<Notification> findById(NotificationId id);
}
