package com.empresa.notification.channels.sms;

import com.empresa.notification.domain.model.Notification;
import com.empresa.notification.domain.model.NotificationChannel;
import com.empresa.notification.output.SmsSenderOutPort;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * Adaptador de salida para envio de SMS.
 *
 * Implementacion STUB: simula el envio con un log INFO.
 * Preparado para integracion con Twilio (u otro proveedor) anadiendo:
 * 1. Dependencia: com.twilio.sdk:twilio
 * 2. Configuracion: twilio.account-sid, twilio.auth-token, twilio.from-number
 * 3. Sustituir el log por: Message.creator(new PhoneNumber(to), new PhoneNumber(from), body).create()
 *
 * El contrato del puerto SmsSenderOutPort no cambia al integrar Twilio.
 */
@Slf4j
@Component
public class SmsOutAdapter implements SmsSenderOutPort {

    @Override
    public void send(Notification notification) {
        NotificationChannel.Sms smsChannel = (NotificationChannel.Sms) notification.getChannel();

        // Sin PII en los logs (docs/conventions.md): ni el telefono ni el body, solo IDs y canal.
        log.info("[SMS-STUB] Enviando SMS (notificacion {}, usuario {}, canal SMS)",
                notification.getId(), notification.getUserId());

        // TODO: Integrar Twilio
        // Message.creator(
        //         new PhoneNumber(smsChannel.phone()),
        //         new PhoneNumber(twilioFromNumber),
        //         notification.getContent().body()
        // ).create();

        log.info("[SMS-STUB] SMS simulado enviado correctamente (notificacion {}, usuario {}, canal SMS)",
                notification.getId(), notification.getUserId());
    }
}
