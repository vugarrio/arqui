package es.ugarrio.arqui.notification.channels.web;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.redis.connection.Message;
import org.springframework.data.redis.connection.MessageListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;

/**
 * Suscriptor del canal de fanout (fase 5, sse-multipod-fanout §5): todos los pods
 * reciben todos los mensajes; entrega SOLO el que tenga la conexion del usuario en
 * su registro local (deliver devuelve false en los demas, sin efecto).
 *
 * Un mensaje malformado se loguea y se descarta: el canal es fire-and-forget (la
 * durabilidad la pone Postgres via catch-up) y una excepcion aqui solo romperia
 * el hilo del RedisMessageListenerContainer.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "notification.web.fanout", havingValue = "redis")
public class RedisWebNotificationListener implements MessageListener {

    private static final JsonMapper MAPPER = JsonMapper.builder().build();

    private final LocalSseConnectionRegistry registry;

    @Override
    public void onMessage(Message message, byte[] pattern) {
        String body = new String(message.getBody(), StandardCharsets.UTF_8);
        try {
            JsonNode node = MAPPER.readTree(body);
            registry.deliver(
                    node.path("userId").asString(),
                    node.path("eventId").asString(),
                    node.path("payload").asString());
        } catch (RuntimeException ex) {
            log.warn("Mensaje malformado en el canal de fanout web (descartado): {}", ex.getMessage());
        }
    }
}
