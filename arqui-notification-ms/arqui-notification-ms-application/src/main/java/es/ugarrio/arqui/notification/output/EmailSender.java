package es.ugarrio.arqui.notification.output;

import es.ugarrio.arqui.notification.domain.model.Notification;

/**
 * Puerto de salida para el canal de envio por Email.
 * La implementacion concreta vive en infra-output-channels.
 */
public interface EmailSender {

    void send(Notification notification);
}
