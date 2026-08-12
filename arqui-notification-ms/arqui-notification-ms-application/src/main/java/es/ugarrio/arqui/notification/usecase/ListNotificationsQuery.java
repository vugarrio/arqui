package es.ugarrio.arqui.notification.usecase;

import java.util.UUID;

/**
 * Query de entrada para el caso de uso ListNotifications.
 * Incluye criterios de filtrado y paginacion.
 */
public record ListNotificationsQuery(
        UUID userId,
        String channel,
        String status,
        int page,
        int size) {

    public ListNotificationsQuery {
        if (userId == null) throw new IllegalArgumentException("userId es obligatorio para listar notificaciones");
        if (page < 0) throw new IllegalArgumentException("page no puede ser negativo");
        if (size < 1 || size > 100) throw new IllegalArgumentException("size debe estar entre 1 y 100");
    }
}
