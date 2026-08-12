package es.ugarrio.arqui.notification.channels.web;

import es.ugarrio.arqui.notification.domain.model.Notification;
import es.ugarrio.arqui.notification.output.SseConnection;
import es.ugarrio.arqui.notification.output.SseConnectionRegistry;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * Registro LOCAL de conexiones SSE de este pod (fase 5, sse-multipod-fanout §7).
 * La distribucion entre pods es cosa del fanout (Redis Pub/Sub); aqui solo vive
 * el mapa userId → emitter y la entrega fisica por la conexion de este proceso.
 *
 * Implementa {@link SseConnectionRegistry} (D-1): el puerto solo conoce
 * {@link SseConnection}, opaco; este adapter es el único que sabe que por dentro
 * lleva un {@code SseEmitter} de Spring MVC, y lo desenvuelve en el borde
 * (register/remove). deliver()/heartbeat() son internos, nunca cruzan el puerto,
 * así que siguen operando sobre SseEmitter directamente.
 *
 * Gestion de emitters:
 * - ConcurrentHashMap garantiza acceso thread-safe sin sincronizacion explicita.
 * - Un usuario solo puede tener un emitter activo simultaneamente en este pod.
 *   Si abre una nueva conexion SSE, el emitter anterior se completa y reemplaza.
 * - Toda retirada es CONDICIONAL POR IDENTIDAD (remove(clave, valor)): solo se
 *   borra la entrada si el emitter que la solicita sigue siendo el activo. Asi,
 *   el onCompletion tardio del emitter reemplazado (disparado por su complete()
 *   durante el reemplazo) no borra la conexion nueva registrada bajo la misma clave.
 * - Se retira en onCompletion/onError del controller REST, al fallar un send de
 *   deliver o al fallar el heartbeat.
 *
 * Heartbeat (§8): comentario SSE cada N segundos para que LB/ingress no corten la
 * conexion ociosa; un send fallido delata la conexion muerta y la retira del mapa.
 */
@Slf4j
@Component
public class LocalSseConnectionRegistry implements SseConnectionRegistry {

    private final ConcurrentMap<String, SseEmitter> activeEmitters = new ConcurrentHashMap<>();

    @Override
    public void register(String userId, SseConnection connection) {
        SseEmitter emitter = asEmitter(connection);
        SseEmitter previous = activeEmitters.put(userId, emitter);
        if (previous != null) {
            log.info("Reemplazando emitter SSE anterior para userId={}", userId);
            previous.complete();
        }
        log.info("Emitter SSE registrado para userId={}. Total activos: {}", userId, activeEmitters.size());
    }

    @Override
    public void remove(String userId, SseConnection connection) {
        removeIfCurrent(userId, asEmitter(connection));
    }

    private void removeIfCurrent(String userId, SseEmitter emitter) {
        if (activeEmitters.remove(userId, emitter)) {
            log.info("Emitter SSE eliminado para userId={}. Total activos: {}", userId, activeEmitters.size());
        } else {
            log.debug("removeEmitter ignorado para userId={}: el emitter ya no es el activo", userId);
        }
    }

    /**
     * Entrega por la conexion de ESTE pod.
     *
     * @return true si el evento se envio por una conexion viva de este proceso;
     *         false si este pod no tiene al usuario o su conexion estaba muerta
     */
    public boolean deliver(String userId, String eventId, String payloadJson) {
        SseEmitter emitter = activeEmitters.get(userId);
        if (emitter == null) {
            return false;
        }
        try {
            emitter.send(SseEmitter.event()
                    .id(eventId)
                    .name("notification")
                    .data(payloadJson));
            log.info("Evento SSE enviado a userId={} para notificacion={}", userId, eventId);
            return true;
        } catch (IOException | IllegalStateException ex) {
            // IOException: conexion TCP rota. IllegalStateException: emitter ya
            // completado (carrera con el cierre del cliente). En ambos casos la
            // conexion esta muerta para este pod. Retirada por identidad: solo si
            // el emitter que fallo sigue siendo el activo.
            log.warn("Conexion SSE muerta para userId={}: {}", userId, ex.getMessage());
            removeIfCurrent(userId, emitter);
            return false;
        }
    }

    /**
     * Catch-up al reconectar (§6): encolado LOCAL directo por el emitter de este
     * pod, sin pasar por el fanout — a diferencia de la entrega en vivo, lo
     * pendiente solo interesa a la conexion que acaba de abrirse aqui. Mismo
     * formato de evento que la entrega en vivo (id = id de la notificacion,
     * para deduplicar en cliente).
     *
     * El int devuelto son eventos INTENTADOS: llamado antes de que Spring
     * materialice la respuesta, send() bufferiza sin poder fallar (no hay
     * entrega confirmada; las conexiones muertas las delata la entrega en vivo
     * o el heartbeat). Si un send falla igualmente (emitter completado o ya
     * inicializado y roto), deliver retira la conexion y el bucle se
     * interrumpe: el resto queda en Postgres para el siguiente catch-up.
     */
    @Override
    public int catchUp(String userId, List<Notification> pending) {
        int delivered = 0;
        for (Notification notification : pending) {
            if (!deliver(userId, notification.getId().toString(), SseEventPayloads.of(notification))) {
                log.warn("Catch-up SSE interrumpido para userId={} en notificacion={}",
                        userId, notification.getId());
                break;
            }
            delivered++;
        }
        return delivered;
    }

    /**
     * Keep-alive periodico (§8): un comentario SSE ":ping" por conexion. Los LB e
     * ingress de K8s cortan conexiones HTTP ociosas (~60 s); ademas, un send
     * fallido delata la conexion muerta y la retira del registro.
     */
    @Scheduled(fixedRateString = "${notification.web.heartbeat-ms:25000}")
    void heartbeat() {
        activeEmitters.forEach((userId, emitter) -> {
            try {
                emitter.send(SseEmitter.event().comment("ping"));
            } catch (IOException | IllegalStateException ex) {
                log.info("Heartbeat fallido para userId={}: conexion retirada", userId);
                removeIfCurrent(userId, emitter);
                try {
                    // Libera la request async del emitter muerto. Seguro frente a la
                    // carrera de reconexion: la retirada anterior es por identidad.
                    emitter.completeWithError(ex);
                } catch (Exception ignored) {
                    // ya estaba completado por el cliente; nada que liberar
                }
            }
        });
    }

    private static SseEmitter asEmitter(SseConnection connection) {
        return (SseEmitter) connection.handle();
    }
}
