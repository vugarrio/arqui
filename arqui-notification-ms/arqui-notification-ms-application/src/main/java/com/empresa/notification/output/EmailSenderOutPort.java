package com.empresa.notification.output;

import com.empresa.notification.domain.model.Notification;

/**
 * Puerto de salida para el canal de envio por Email.
 * La implementacion concreta vive en infra-output-channels.
 */
public interface EmailSenderOutPort {

    void send(Notification notification);
}
