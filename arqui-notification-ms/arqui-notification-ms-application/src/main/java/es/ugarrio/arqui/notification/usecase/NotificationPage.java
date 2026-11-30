package es.ugarrio.arqui.notification.usecase;

import es.ugarrio.arqui.notification.domain.model.Notification;

import java.util.List;

/**
 * Resultado paginado de notificaciones.
 * Se devuelve desde ListNotificationsUseCase.
 */
public record NotificationPage(
        List<Notification> content,
        int page,
        int size,
        long totalElements,
        int totalPages) {

    public static NotificationPage of(List<Notification> content, int page, int size, long totalElements) {
        int totalPages = size > 0 ? (int) Math.ceil((double) totalElements / size) : 0;
        return new NotificationPage(content, page, size, totalElements, totalPages);
    }
}
