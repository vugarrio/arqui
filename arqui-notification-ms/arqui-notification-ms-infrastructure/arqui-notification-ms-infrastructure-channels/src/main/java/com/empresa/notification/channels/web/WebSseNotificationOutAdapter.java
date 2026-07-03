package com.empresa.notification.channels.web;

import com.empresa.notification.domain.model.Notification;
import com.empresa.notification.domain.model.NotificationChannel;
import com.empresa.notification.output.SseEmitterRegistryPort;
import com.empresa.notification.output.WebNotificationOutPort;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * Adaptador de salida para notificaciones Web en tiempo real via Server-Sent Events.
 *
 * Implementa dos puertos:
 * - WebNotificationOutPort: usado por los casos de uso para entregar notificaciones
 * - SseEmitterRegistryPort: usado por SseController para registrar/eliminar emitters
 *
 * Gestion de emitters:
 * - ConcurrentHashMap garantiza acceso thread-safe sin sincronizacion explicita.
 * - Un usuario solo puede tener un emitter activo simultaneamente.
 *   Si abre una nueva conexion SSE, el emitter anterior se reemplaza.
 * - Los emitters se eliminan automaticamente en onCompletion/onTimeout/onError
 *   del SseController.
 *
 * Limitaciones conocidas del MVP:
 * - No funciona en despliegues multi-instancia: el emitter vive en memoria de un nodo.
 *   Para produccion multi-instancia usar Redis Pub/Sub o similar para fanout entre nodos.
 * - Sin autenticacion del userId: el header X-User-Id no se valida contra JWT en MVP.
 */
@Slf4j
@Component
public class WebSseNotificationOutAdapter implements WebNotificationOutPort, SseEmitterRegistryPort {

    private final ConcurrentMap<String, SseEmitter> activeEmitters = new ConcurrentHashMap<>();

    /**
     * Registra un nuevo SseEmitter para el usuario indicado.
     * Si ya existia un emitter previo, lo completa antes de reemplazarlo.
     *
     * @param userId  identificador del usuario
     * @param emitter el nuevo emitter SSE
     */
    public void registerEmitter(String userId, SseEmitter emitter) {
        SseEmitter previous = activeEmitters.put(userId, emitter);
        if (previous != null) {
            log.info("Reemplazando emitter SSE anterior para userId={}", userId);
            previous.complete();
        }
        log.info("Emitter SSE registrado para userId={}. Total activos: {}", userId, activeEmitters.size());
    }

    /**
     * Elimina el emitter del usuario del mapa de activos.
     * Llamado desde SseController en onCompletion/onTimeout/onError.
     *
     * @param userId identificador del usuario
     */
    public void removeEmitter(String userId) {
        activeEmitters.remove(userId);
        log.info("Emitter SSE eliminado para userId={}. Total activos: {}", userId, activeEmitters.size());
    }

    @Override
    public boolean push(Notification notification) {
        NotificationChannel.Web webChannel = (NotificationChannel.Web) notification.getChannel();
        String userId = webChannel.userId();

        SseEmitter emitter = activeEmitters.get(userId);
        if (emitter == null) {
            log.debug("No hay emitter SSE activo para userId={}. Notificacion {} no entregada en tiempo real.",
                    userId, notification.getId());
            return false;
        }

        try {
            SseEmitter.SseEventBuilder event = SseEmitter.event()
                    .id(notification.getId().toString())
                    .name("notification")
                    .data(buildEventPayload(notification));

            emitter.send(event);
            log.info("Evento SSE enviado a userId={} para notificacion={}", userId, notification.getId());
            return true;
        } catch (IOException ex) {
            log.error("Error al enviar evento SSE a userId={}: {}", userId, ex.getMessage());
            removeEmitter(userId);
            return false;
        }
    }

    /**
     * Construye el payload JSON del evento SSE.
     * En produccion se recomienda usar ObjectMapper para serializar un DTO.
     */
    private String buildEventPayload(Notification notification) {
        return String.format(
                """
                {"id":"%s","userId":"%s","channel":"%s","priority":"%s","subject":"%s","body":"%s"}""",
                notification.getId(),
                notification.getUserId(),
                notification.getChannel().channelType(),
                notification.getPriority().name(),
                notification.getContent().subject() != null ? notification.getContent().subject() : "",
                escapeJson(notification.getContent().body())
        );
    }

    private String escapeJson(String value) {
        if (value == null) return "";
        return value.replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\n", "\\n")
                .replace("\r", "\\r");
    }
}
