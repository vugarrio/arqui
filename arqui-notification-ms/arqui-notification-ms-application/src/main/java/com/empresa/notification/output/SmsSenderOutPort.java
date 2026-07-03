package com.empresa.notification.output;

import com.empresa.notification.domain.model.Notification;

/**
 * Puerto de salida para el canal de envio por SMS.
 * La implementacion concreta vive en infra-output-channels.
 * Preparado para integracion futura con Twilio u otro proveedor.
 */
public interface SmsSenderOutPort {

    void send(Notification notification);
}
