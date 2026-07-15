package com.empresa.notification.channels.email;

import com.empresa.notification.domain.model.Notification;
import com.empresa.notification.domain.model.NotificationChannel;
import com.empresa.notification.output.EmailSenderOutPort;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;

/**
 * Adaptador de salida para envio de notificaciones via Email.
 * Usa JavaMailSender de Spring Boot (spring-boot-starter-mail).
 *
 * Configuracion requerida en application.yml:
 *   spring.mail.host, spring.mail.port, spring.mail.username, spring.mail.password
 *
 * Para produccion se recomienda:
 * - Configurar autenticacion TLS/STARTTLS
 * - Anadir pool de conexiones SMTP si el volumen lo requiere
 * - Implementar retry con Resilience4j para fallos transitorios
 */
@Slf4j
@Component
public class EmailOutAdapter implements EmailSenderOutPort {

    private final JavaMailSender mailSender;
    private final String fromAddress;

    public EmailOutAdapter(JavaMailSender mailSender,
                           @Value("${notification.email.from:tienda@arqui.local}") String fromAddress) {
        this.mailSender = mailSender;
        this.fromAddress = fromAddress;
    }

    @Override
    public void send(Notification notification) {
        NotificationChannel.Email emailChannel = (NotificationChannel.Email) notification.getChannel();

        // Sin PII en los logs (docs/conventions.md): la direccion no se loguea, solo IDs y canal.
        log.info("Enviando email (notificacion {}, usuario {}, canal EMAIL)",
                notification.getId(), notification.getUserId());

        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(fromAddress);   // F3-A2: remitente de la tienda (configurable)
        message.setTo(emailChannel.address());
        message.setSubject(notification.getContent().subject() != null
                ? notification.getContent().subject()
                : "(Sin asunto)");
        message.setText(notification.getContent().body());

        try {
            mailSender.send(message);
            log.info("Email enviado correctamente (notificacion {}, usuario {}, canal EMAIL)",
                    notification.getId(), notification.getUserId());
        } catch (Exception ex) {
            log.error("Error al enviar email (notificacion {}, usuario {}, canal EMAIL): {}",
                    notification.getId(), notification.getUserId(), ex.getMessage(), ex);
            throw ex;
        }
    }
}
