package com.empresa.notification.usecase;

import com.empresa.notification.domain.model.Notification;
import com.empresa.notification.domain.model.NotificationId;

import java.util.Optional;

/**
 * Puerto de entrada para obtener una notificacion por su identificador.
 */
public interface GetNotificationUseCase {

    Optional<Notification> findById(NotificationId id);
}
