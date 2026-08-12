package es.ugarrio.arqui.notification.output;

import es.ugarrio.arqui.notification.domain.model.Notification;

/**
 * Puerto de salida para el canal de envio por SMS.
 * La implementacion concreta vive en infra-output-channels.
 * Preparado para integracion futura con Twilio u otro proveedor.
 */
public interface SmsSender {

    void send(Notification notification);
}
