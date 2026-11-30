package es.ugarrio.arqui.notification.output;

import es.ugarrio.arqui.notification.domain.model.Notification;
import es.ugarrio.arqui.notification.domain.model.NotificationId;
import es.ugarrio.arqui.notification.domain.model.UserId;

import java.util.List;
import java.util.Optional;

/**
 * Puerto de salida (driven port) para consultar notificaciones.
 * La implementacion concreta vive en infra-output-persistence.
 */
public interface NotificationFinder {

    Optional<Notification> findById(NotificationId id);

    List<Notification> findByUserId(UserId userId, int page, int size, String channel, String status);

    long countByUserId(UserId userId, String channel, String status);
}
