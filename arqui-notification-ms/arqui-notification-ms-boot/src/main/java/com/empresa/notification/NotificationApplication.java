package com.empresa.notification;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Punto de entrada del microservicio de notificaciones.
 *
 * Composition root: este modulo es el unico que conoce todos los adaptadores.
 * Spring escanea el package base com.empresa.notification y carga todos los
 * @Component, @Service, @Repository, @RestController de todos los modulos.
 *
 * Diagrama de dependencias:
 *   boot -> infra-input-rest  -> application -> domain
 *   boot -> infra-output-persistence -> application -> domain
 *   boot -> infra-output-channels -> application -> domain
 */
@SpringBootApplication
public class NotificationApplication {

    public static void main(String[] args) {
        SpringApplication.run(NotificationApplication.class, args);
    }
}
