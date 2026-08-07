package com.empresa.notification.channels.email;

import com.empresa.notification.domain.model.Notification;
import com.empresa.notification.domain.model.NotificationChannel;
import com.empresa.notification.domain.model.NotificationContent;
import com.empresa.notification.domain.model.NotificationId;
import com.empresa.notification.domain.model.NotificationPriority;
import com.empresa.notification.domain.model.NotificationStatus;
import com.empresa.notification.domain.model.RecipientContact;
import com.empresa.notification.domain.model.UserId;
import com.empresa.notification.output.EmailSenderOutPort;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.mail.MailAuthenticationException;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.resilience.annotation.EnableResilientMethods;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * El @Retryable de EmailOutAdapter es AOP por proxy: si faltara @EnableResilientMethods o el
 * bean no fuese proxyable, la anotacion quedaria de adorno y NADIE se enteraria (el email
 * simplemente no se reintentaria). Este test levanta el contexto minimo que lo activa y
 * comprueba el numero real de intentos contra el SMTP.
 *
 * Doble a mano (estilo del micro, sin Mockito): un JavaMailSender que cuenta invocaciones y
 * falla las N primeras.
 */
class EmailOutAdapterRetryTest {

    private AnnotationConfigApplicationContext context;

    @AfterEach
    void closeContext() {
        if (context != null) {
            context.close();
        }
    }

    @Test
    @DisplayName("un SMTP con un fallo transitorio se reintenta hasta que responde: 3 intentos, sin excepcion")
    void reintentaLosFallosTransitoriosDelSmtp() {
        CountingMailSender mailSender = new CountingMailSender(2, new MailSendException("SMTP no disponible"));
        EmailSenderOutPort adapter = adapterWith(mailSender);

        adapter.send(emailNotification());

        // 1 intento inicial + 2 reintentos (maxRetries = 2): el tercero encuentra el SMTP arriba
        assertThat(mailSender.attempts).isEqualTo(3);
    }

    @Test
    @DisplayName("agotados los reintentos, el fallo propaga: el consumer de Kafka debe poder verlo y acabar en DLQ")
    void agotadosLosReintentosElFalloPropaga() {
        CountingMailSender mailSender = new CountingMailSender(Integer.MAX_VALUE, new MailSendException("SMTP caido"));
        EmailSenderOutPort adapter = adapterWith(mailSender);

        assertThatThrownBy(() -> adapter.send(emailNotification()))
                .isInstanceOf(MailSendException.class);

        assertThat(mailSender.attempts).isEqualTo(3);
    }

    @Test
    @DisplayName("las credenciales rechazadas NO se reintentan: reintentar no arregla un usuario/password malo")
    void noReintentaLosFallosDeAutenticacion() {
        CountingMailSender mailSender =
                new CountingMailSender(Integer.MAX_VALUE, new MailAuthenticationException("credenciales invalidas"));
        EmailSenderOutPort adapter = adapterWith(mailSender);

        assertThatThrownBy(() -> adapter.send(emailNotification()))
                .isInstanceOf(MailAuthenticationException.class);

        assertThat(mailSender.attempts).isEqualTo(1);
    }

    /** Contexto minimo: lo unico que hace falta para que el proxy de @Retryable exista. */
    private EmailSenderOutPort adapterWith(JavaMailSenderImpl mailSender) {
        context = new AnnotationConfigApplicationContext();
        context.registerBean(JavaMailSenderImpl.class, () -> mailSender);
        context.registerBean(EmailOutAdapter.class,
                () -> new EmailOutAdapter(mailSender, "tienda@arqui.local"));
        context.register(ResilienceConfig.class);
        context.refresh();
        return context.getBean(EmailSenderOutPort.class);
    }

    @EnableResilientMethods
    static class ResilienceConfig { }

    private Notification emailNotification() {
        UUID userId = UUID.randomUUID();
        return new Notification(
                NotificationId.of(UUID.randomUUID()),
                UserId.of(userId),
                new NotificationChannel.Email("cliente@ejemplo.com"),
                new NotificationStatus.Pending(),
                NotificationPriority.HIGH,
                NotificationContent.of("Pedido confirmado", "Gracias por tu compra"),
                RecipientContact.of("cliente@ejemplo.com"),
                Instant.now(),
                Instant.now(),
                null);
    }

    /** Falla las {@code failures} primeras invocaciones y a partir de ahi entrega. */
    static final class CountingMailSender extends JavaMailSenderImpl {
        private final int failures;
        private final RuntimeException error;
        int attempts;

        CountingMailSender(int failures, RuntimeException error) {
            this.failures = failures;
            this.error = error;
        }

        @Override
        public void send(SimpleMailMessage... simpleMessages) {
            attempts++;
            if (attempts <= failures) {
                throw error;
            }
        }
    }
}
