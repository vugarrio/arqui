package es.ugarrio.arqui.notification.channels.web;

import es.ugarrio.arqui.notification.domain.model.Notification;
import es.ugarrio.arqui.notification.domain.model.NotificationChannel;
import es.ugarrio.arqui.notification.domain.model.NotificationContent;
import es.ugarrio.arqui.notification.domain.model.NotificationId;
import es.ugarrio.arqui.notification.domain.model.NotificationPriority;
import es.ugarrio.arqui.notification.domain.model.NotificationStatus;
import es.ugarrio.arqui.notification.domain.model.RecipientContact;
import es.ugarrio.arqui.notification.domain.model.UserId;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Publisher del fanout multi-pod (fase 5, sse-multipod-fanout §5): push NO entrega
 * localmente — publica el mensaje {userId, eventId, payload} en el canal Redis y
 * devuelve true (fire-and-forget: entregara el pod que tenga la conexion).
 *
 * Dobles a mano (estilo del micro, sin Mockito): un StringRedisTemplate que
 * registra los convertAndSend sin tocar ninguna conexion Redis.
 */
class RedisWebNotificationTest {

    private static final JsonMapper MAPPER = JsonMapper.builder().build();

    private final RecordingRedisTemplate redisTemplate = new RecordingRedisTemplate();
    private final RedisWebNotification adapter =
            new RedisWebNotification(redisTemplate, "web-notifications");

    @Test
    @DisplayName("push publica en el canal Redis y devuelve true (publicado, no entregado)")
    void pushPublicaEnElCanalRedis() {
        Notification notification = webNotification();

        boolean result = adapter.push(notification);

        assertThat(result).isTrue();
        assertThat(redisTemplate.channels).containsExactly("web-notifications");
        JsonNode message = MAPPER.readTree(redisTemplate.messages.getFirst());
        assertThat(message.path("userId").asString())
                .isEqualTo(((NotificationChannel.Web) notification.getChannel()).userId());
        assertThat(message.path("eventId").asString())
                .isEqualTo(notification.getId().toString());
        assertThat(message.path("payload").asString())
                .isEqualTo(SseEventPayloads.of(notification));
    }

    @Test
    @DisplayName("el payload del mensaje es el JSON del evento SSE, recuperable aunque lleve comillas y tildes")
    void elPayloadViajaIntactoDentroDelMensaje() {
        Notification notification = webNotification("Pedido \"urgente\"", "Cuerpo con tildes áéí\ny salto");

        adapter.push(notification);

        JsonNode message = MAPPER.readTree(redisTemplate.messages.getFirst());
        JsonNode payload = MAPPER.readTree(message.path("payload").asString());
        assertThat(payload.path("subject").asString()).isEqualTo("Pedido \"urgente\"");
        assertThat(payload.path("body").asString()).isEqualTo("Cuerpo con tildes áéí\ny salto");
    }

    private Notification webNotification() {
        return webNotification("Pedido enviado", "cuerpo");
    }

    private Notification webNotification(String subject, String body) {
        UUID userId = UUID.randomUUID();
        return new Notification(
                NotificationId.of(UUID.randomUUID()),
                UserId.of(userId),
                new NotificationChannel.Web(userId.toString()),
                new NotificationStatus.Sent(Instant.now()),
                NotificationPriority.NORMAL,
                NotificationContent.of(subject, body),
                RecipientContact.of(userId.toString()),
                Instant.now(),
                Instant.now(),
                null);
    }

    /** Registra los PUBLISH sin conexion Redis real. */
    static final class RecordingRedisTemplate extends StringRedisTemplate {
        final List<String> channels = new ArrayList<>();
        final List<String> messages = new ArrayList<>();

        @Override
        public Long convertAndSend(String channel, Object message) {
            channels.add(channel);
            messages.add((String) message);
            return 1L;
        }
    }
}
