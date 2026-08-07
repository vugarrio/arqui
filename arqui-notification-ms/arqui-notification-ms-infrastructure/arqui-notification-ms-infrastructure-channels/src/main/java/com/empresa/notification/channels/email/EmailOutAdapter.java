package com.empresa.notification.channels.email;

import com.empresa.notification.domain.model.Notification;
import com.empresa.notification.domain.model.NotificationChannel;
import com.empresa.notification.output.EmailSenderOutPort;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Proxyable;
import org.springframework.context.annotation.ProxyType;
import org.springframework.mail.MailAuthenticationException;
import org.springframework.mail.MailParseException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.resilience.annotation.Retryable;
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
 */
@Slf4j
@Component
// CGLIB para ESTE bean, no en global. Con el proxy JDK por defecto (basado en la interfaz
// EmailSenderOutPort) el @Retryable de abajo se ignora en silencio: la anotacion vive en la
// implementacion, no en el port — y el port no puede llevarla, es del modulo application, que
// ArchUnit mantiene libre de framework. Verificado por EmailOutAdapterRetryTest.
@Proxyable(ProxyType.TARGET_CLASS)
public class EmailOutAdapter implements EmailSenderOutPort {

    private final JavaMailSender mailSender;
    private final String fromAddress;

    public EmailOutAdapter(JavaMailSender mailSender,
                           @Value("${notification.email.from:tienda@arqui.local}") String fromAddress) {
        this.mailSender = mailSender;
        this.fromAddress = fromAddress;
    }

    /**
     * Reintento de fallos transitorios del SMTP (Framework 7, sin Resilience4j: 3 intentos
     * como mucho, 500 ms y 1 s de espera). Se excluye lo que reintentar NO arregla: mensaje
     * mal formado y credenciales rechazadas.
     *
     * Ojo al encadenamiento: en el camino de Kafka (OrderPaid) esto queda DENTRO del
     * reintento del consumer (DefaultErrorHandler, 5 x 2 s + DLQ), asi que los intentos se
     * multiplican y cada uno retiene el hilo del listener — por eso los parametros son
     * cortos y no los de un backoff largo. Donde de verdad aporta es en el camino REST
     * (POST /notifications), que no tiene ninguna otra red: alli SendNotificationUseCaseImpl
     * se traga el fallo y deja la Notification FAILED sin que nadie reintente.
     */
    @Override
    @Retryable(maxRetries = 2, delay = 500, multiplier = 2.0,
            excludes = {MailParseException.class, MailAuthenticationException.class})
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
