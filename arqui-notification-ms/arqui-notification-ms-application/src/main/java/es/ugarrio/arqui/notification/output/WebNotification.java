package es.ugarrio.arqui.notification.output;

import es.ugarrio.arqui.notification.domain.model.Notification;

/**
 * Puerto de salida para notificaciones WEB en tiempo real via Server-Sent Events.
 * La implementacion concreta vive en infra-output-channels.
 */
public interface WebNotification {

    /**
     * Intenta entregar la notificacion al usuario conectado via SSE.
     *
     * @param notification la notificacion a entregar
     * @return true si el usuario estaba conectado y se entrego el evento,
     *         false si el usuario no tiene una conexion SSE activa
     */
    boolean push(Notification notification);
}
