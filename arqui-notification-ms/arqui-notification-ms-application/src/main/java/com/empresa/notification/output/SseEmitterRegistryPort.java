package com.empresa.notification.output;

import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * Puerto de salida para el registro de emitters SSE.
 *
 * Necesario para desacoplar el adaptador REST (NotificationRestController) del
 * registro local de conexiones (LocalSseEmitterRegistry) sin violar la
 * restriccion que impide dependencias directas entre modulos de infraestructura.
 *
 * Flujo:
 *   NotificationRestController (infra-input-rest)
 *       -> SseEmitterRegistryPort (application)
 *           <- LocalSseEmitterRegistry (infra-output-channels)
 *
 * NOTA: SseEmitter es una clase de Spring Web MVC. Se acepta como excepcion
 * pragmatica en este puerto porque SSE es un concepto HTTP por definicion
 * y no existe una abstraccion mas pura sin introducir mas complejidad.
 * En un contexto reactive (WebFlux) se usaria Flux<ServerSentEvent<T>>.
 */
public interface SseEmitterRegistryPort {

    void registerEmitter(String userId, SseEmitter emitter);

    /**
     * Retira la conexion del usuario SOLO si el emitter indicado sigue siendo el
     * activo (retirada condicional por identidad). Evita la carrera de reconexion:
     * el complete() del emitter reemplazado dispara su onCompletion tardio, que
     * NO debe borrar al emitter nuevo registrado bajo la misma clave.
     *
     * @param userId  identificador del usuario
     * @param emitter el emitter que solicita su propia retirada
     */
    void removeEmitter(String userId, SseEmitter emitter);
}
