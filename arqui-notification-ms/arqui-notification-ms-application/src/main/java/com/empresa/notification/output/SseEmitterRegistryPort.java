package com.empresa.notification.output;

import com.empresa.notification.domain.model.Notification;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;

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

    /**
     * Catch-up al abrir el stream (fase 5, sse-multipod-fanout §6): encola las
     * notificaciones pendientes por la conexion LOCAL recien registrada de este
     * pod, en el orden recibido. Entrega directa por el emitter: NUNCA atraviesa
     * el fanout entre pods (WebNotificationOutPort), sea cual sea el valor de
     * notification.web.fanout — lo pendiente solo interesa al usuario que acaba
     * de reconectar a ESTE proceso.
     *
     * Semantica del resultado: son eventos INTENTADOS/encolados, no entrega
     * confirmada. En el flujo tipico (emitter recien creado cuya respuesta aun
     * no materializo Spring) los send() se bufferizan sin poder fallar; la
     * deteccion de conexion muerta aplica a la entrega en vivo posterior a la
     * inicializacion. Si aun asi un send falla (emitter ya completado o
     * inicializado y roto), el catch-up se interrumpe, el registro retira la
     * conexion y el resto queda en Postgres para el siguiente catch-up.
     *
     * @param userId  identificador del usuario reconectado
     * @param pending notificaciones no leidas a encolar, en orden de entrega
     * @return cuantas se llegaron a encolar/intentar (0..pending.size())
     */
    int catchUp(String userId, List<Notification> pending);
}
