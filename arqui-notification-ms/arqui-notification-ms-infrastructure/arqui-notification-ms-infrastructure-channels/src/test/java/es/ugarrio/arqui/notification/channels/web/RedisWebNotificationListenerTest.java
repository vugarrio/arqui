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
import org.springframework.data.redis.connection.DefaultMessage;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

/**
 * Suscriptor del canal de fanout (fase 5, sse-multipod-fanout §5): cada pod recibe
 * TODOS los mensajes y delega en su registro LOCAL — entrega solo el pod que tenga
 * la conexion del usuario (deliver devuelve false en los demas, sin efecto).
 *
 * Dobles a mano (estilo del micro, sin Mockito): un LocalSseConnectionRegistry que
 * registra las entregas pedidas.
 */
class RedisWebNotificationListenerTest {

    private static final byte[] CHANNEL = "web-notifications".getBytes(StandardCharsets.UTF_8);

    private final RecordingRegistry registry = new RecordingRegistry();
    private final RedisWebNotificationListener listener = new RedisWebNotificationListener(registry);

    @Test
    @DisplayName("el listener pide la entrega al registro local (entrega solo si este pod tiene la conexion)")
    void elListenerEntregaSoloSiEstePodTieneLaConexion() {
        listener.onMessage(new DefaultMessage(CHANNEL,
                "{\"userId\":\"u1\",\"eventId\":\"n1\",\"payload\":\"{}\"}"
                        .getBytes(StandardCharsets.UTF_8)), null);

        assertThat(registry.deliveries).containsExactly(new Delivery("u1", "n1", "{}"));
    }

    @Test
    @DisplayName("un mensaje malformado no revienta el contenedor: se loguea y se sigue")
    void mensajeMalformadoNoRevientaElContenedor() {
        assertThatCode(() -> listener.onMessage(
                new DefaultMessage(CHANNEL, "esto no es JSON".getBytes(StandardCharsets.UTF_8)), null))
                .doesNotThrowAnyException();

        assertThat(registry.deliveries).isEmpty();
    }

    @Test
    @DisplayName("roundtrip publisher → listener: el payload SSE llega intacto al registro del pod suscriptor")
    void roundtripPublicaEscuchaYEntrega() {
        Notification notification = webNotification(
                "Pedido \"urgente\" enviado", "Cuerpo con tildes áéíóú\ny salto de linea");
        RedisWebNotificationTest.RecordingRedisTemplate redisTemplate =
                new RedisWebNotificationTest.RecordingRedisTemplate();
        RedisWebNotification publisher =
                new RedisWebNotification(redisTemplate, "web-notifications");

        publisher.push(notification);
        listener.onMessage(new DefaultMessage(CHANNEL,
                redisTemplate.messages.getFirst().getBytes(StandardCharsets.UTF_8)), null);

        NotificationChannel.Web webChannel = (NotificationChannel.Web) notification.getChannel();
        assertThat(registry.deliveries).containsExactly(new Delivery(
                webChannel.userId(),
                notification.getId().toString(),
                SseEventPayloads.of(notification)));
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

    private record Delivery(String userId, String eventId, String payloadJson) {
    }

    /** Registra las entregas pedidas sin emitters reales. */
    private static final class RecordingRegistry extends LocalSseConnectionRegistry {
        private final List<Delivery> deliveries = new ArrayList<>();

        @Override
        public boolean deliver(String userId, String eventId, String payloadJson) {
            deliveries.add(new Delivery(userId, eventId, payloadJson));
            return true;
        }
    }
}
