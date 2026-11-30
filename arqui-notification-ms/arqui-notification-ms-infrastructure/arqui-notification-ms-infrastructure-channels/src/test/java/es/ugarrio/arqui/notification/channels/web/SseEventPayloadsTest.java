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
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Formato del payload de los eventos SSE (compartido por la entrega local y el
 * fanout Redis). Cada payload debe ser JSON VALIDO con los campos exactos
 * id, userId, channel, priority, subject, body — el cliente web (Task 15) lo
 * parseara tal cual. Se verifica parseando de vuelta con Jackson, no comparando
 * strings, para cubrir el escapado de comillas, saltos de linea y tildes.
 */
class SseEventPayloadsTest {

    private static final JsonMapper MAPPER = JsonMapper.builder().build();

    @Test
    @DisplayName("el payload lleva exactamente los campos id, userId, channel, priority, subject y body")
    void payloadConCamposExactos() {
        UUID userId = UUID.randomUUID();
        UUID notificationId = UUID.randomUUID();
        Notification notification = webNotification(notificationId, userId,
                "Pedido enviado", "Tu pedido esta en camino");

        JsonNode node = MAPPER.readTree(SseEventPayloads.of(notification));

        assertThat(node.propertyNames()).containsExactlyInAnyOrder(
                "id", "userId", "channel", "priority", "subject", "body");
        assertThat(node.path("id").asString()).isEqualTo(notificationId.toString());
        assertThat(node.path("userId").asString()).isEqualTo(userId.toString());
        assertThat(node.path("channel").asString()).isEqualTo("WEB");
        assertThat(node.path("priority").asString()).isEqualTo("NORMAL");
        assertThat(node.path("subject").asString()).isEqualTo("Pedido enviado");
        assertThat(node.path("body").asString()).isEqualTo("Tu pedido esta en camino");
    }

    @Test
    @DisplayName("subject y body con comillas, saltos de linea y tildes producen JSON valido y recuperable")
    void escapaCaracteresConflictivos() {
        String subject = "Pedido \"urgente\" enviado";
        String body = "Línea 1\nLínea 2 con \"comillas\", tildes áéíóú y ñ\r\ntabulador\tfin";
        Notification notification = webNotification(UUID.randomUUID(), UUID.randomUUID(), subject, body);

        JsonNode node = MAPPER.readTree(SseEventPayloads.of(notification));

        assertThat(node.path("subject").asString()).isEqualTo(subject);
        assertThat(node.path("body").asString()).isEqualTo(body);
    }

    @Test
    @DisplayName("una notificacion sin subject serializa subject como cadena vacia (shape estable para el cliente)")
    void subjectNuloSerializaComoCadenaVacia() {
        UUID userId = UUID.randomUUID();
        Notification notification = new Notification(
                NotificationId.of(UUID.randomUUID()),
                UserId.of(userId),
                new NotificationChannel.Web(userId.toString()),
                new NotificationStatus.Sent(Instant.now()),
                NotificationPriority.NORMAL,
                NotificationContent.bodyOnly("solo cuerpo"),
                RecipientContact.of(userId.toString()),
                Instant.now(),
                Instant.now(),
                null);

        JsonNode node = MAPPER.readTree(SseEventPayloads.of(notification));

        assertThat(node.path("subject").asString()).isEmpty();
        assertThat(node.path("body").asString()).isEqualTo("solo cuerpo");
    }

    private Notification webNotification(UUID notificationId, UUID userId, String subject, String body) {
        return new Notification(
                NotificationId.of(notificationId),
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
}
