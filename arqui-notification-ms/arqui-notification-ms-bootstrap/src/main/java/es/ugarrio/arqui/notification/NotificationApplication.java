package es.ugarrio.arqui.notification;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.resilience.annotation.EnableResilientMethods;

/**
 * Punto de entrada del microservicio de notificaciones.
 *
 * Composition root: este modulo es el unico que conoce todos los adaptadores.
 * Spring escanea el package base es.ugarrio.arqui.notification y carga todos los
 * @Component, @Service, @Repository, @RestController de todos los modulos.
 *
 * Diagrama de dependencias:
 *   bootstrap -> infra-input-rest  -> application -> domain
 *   bootstrap -> infra-output-persistence -> application -> domain
 *   bootstrap -> infra-output-channels -> application -> domain
 */
@SpringBootApplication
@EnableResilientMethods   // activa @Retryable del core (Framework 7): lo usa SmtpEmailSender
public class NotificationApplication {

    public static void main(String[] args) {
        SpringApplication.run(NotificationApplication.class, args);
    }
}
