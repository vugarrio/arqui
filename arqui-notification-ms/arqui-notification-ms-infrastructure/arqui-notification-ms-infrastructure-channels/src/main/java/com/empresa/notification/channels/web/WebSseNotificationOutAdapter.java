package com.empresa.notification.channels.web;

import com.empresa.notification.domain.model.Notification;
import com.empresa.notification.domain.model.NotificationChannel;
import com.empresa.notification.output.WebNotificationOutPort;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Adaptador de salida para notificaciones Web en tiempo real via Server-Sent Events.
 *
 * Entrega LOCAL: delega en LocalSseEmitterRegistry, que mantiene las conexiones
 * SSE de este proceso (fase 5, sse-multipod-fanout §7). En despliegue multi-pod
 * este adapter solo entrega si ESTE pod tiene la conexion del usuario; la
 * distribucion entre pods (Redis Pub/Sub) es un adapter aparte.
 *
 * Toma el port SOLO con notification.web.fanout=local (o sin la property):
 * con fanout=redis se apaga y el port lo implementa RedisPublishingWebAdapter (§5).
 *
 * Si el usuario no esta conectado, la notificacion ya quedo persistida en
 * Postgres y se entregara en el catch-up de no leidas al reconectar (§6).
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "notification.web.fanout", havingValue = "local", matchIfMissing = true)
public class WebSseNotificationOutAdapter implements WebNotificationOutPort {

    private final LocalSseEmitterRegistry registry;

    @Override
    public boolean push(Notification notification) {
        NotificationChannel.Web webChannel = (NotificationChannel.Web) notification.getChannel();
        boolean delivered = registry.deliver(webChannel.userId(),
                notification.getId().toString(), SseEventPayloads.of(notification));
        if (!delivered) {
            log.debug("No hay emitter SSE activo para userId={}. Notificacion {} pendiente de catch-up.",
                    webChannel.userId(), notification.getId());
        }
        return delivered;
    }
}
