package es.ugarrio.arqui.notification.usecase;

/**
 * Puerto de entrada para listar notificaciones paginadas con filtros.
 */
public interface ListNotificationsUseCase {

    NotificationPage list(ListNotificationsQuery query);
}
