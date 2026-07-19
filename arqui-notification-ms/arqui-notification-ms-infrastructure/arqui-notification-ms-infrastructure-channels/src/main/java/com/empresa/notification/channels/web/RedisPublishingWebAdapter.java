package com.empresa.notification.channels.web;

import com.empresa.notification.domain.model.Notification;
import com.empresa.notification.domain.model.NotificationChannel;
import com.empresa.notification.output.WebNotificationOutPort;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * WebNotificationOutPort para multi-pod (fase 5, sse-multipod-fanout §5): el push NO
 * busca la conexion local — publica en Redis Pub/Sub y TODOS los pods lo reciben;
 * entrega el que tenga la conexion (via RedisWebNotificationListener → registro local).
 * true = publicado (fire-and-forget: la durabilidad la pone Postgres, no este canal).
 *
 * Mensaje del canal: JSON {userId, eventId, payload}, donde payload es el JSON del
 * evento SSE ya construido (SseEventPayloads) — el pod suscriptor lo reenvia tal cual.
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "notification.web.fanout", havingValue = "redis")
public class RedisPublishingWebAdapter implements WebNotificationOutPort {

    private static final JsonMapper MAPPER = JsonMapper.builder().build();

    private final StringRedisTemplate redisTemplate;
    private final String channel;

    public RedisPublishingWebAdapter(StringRedisTemplate redisTemplate,
                                     @Value("${notification.web.redis-channel:web-notifications}") String channel) {
        this.redisTemplate = redisTemplate;
        this.channel = channel;
    }

    @Override
    public boolean push(Notification notification) {
        NotificationChannel.Web webChannel = (NotificationChannel.Web) notification.getChannel();
        ObjectNode message = MAPPER.createObjectNode();
        message.put("userId", webChannel.userId());
        message.put("eventId", notification.getId().toString());
        message.put("payload", SseEventPayloads.of(notification));
        redisTemplate.convertAndSend(channel, MAPPER.writeValueAsString(message));
        log.debug("Notificacion {} publicada en Redis para userId={}", notification.getId(), webChannel.userId());
        return true;
    }
}
