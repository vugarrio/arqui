package com.empresa.notification.output;

import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * Puerto de salida para el registro de emitters SSE.
 *
 * Necesario para desacoplar el adaptador REST (SseController) del adaptador
 * de canal (WebSseNotificationOutAdapter) sin violar la restriccion que impide
 * dependencias directas entre modulos de infraestructura.
 *
 * Flujo:
 *   SseController (infra-input-rest)
 *       -> SseEmitterRegistryPort (application)
 *           <- WebSseNotificationOutAdapter (infra-output-channels)
 *
 * NOTA: SseEmitter es una clase de Spring Web MVC. Se acepta como excepcion
 * pragmatica en este puerto porque SSE es un concepto HTTP por definicion
 * y no existe una abstraccion mas pura sin introducir mas complejidad.
 * En un contexto reactive (WebFlux) se usaria Flux<ServerSentEvent<T>>.
 */
public interface SseEmitterRegistryPort {

    void registerEmitter(String userId, SseEmitter emitter);

    void removeEmitter(String userId);
}
