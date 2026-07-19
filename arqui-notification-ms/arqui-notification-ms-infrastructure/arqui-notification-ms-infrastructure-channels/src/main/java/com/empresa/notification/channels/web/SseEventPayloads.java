package com.empresa.notification.channels.web;

import com.empresa.notification.domain.model.Notification;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * Construccion del payload JSON de los eventos SSE de notificaciones.
 *
 * Extraido de WebSseNotificationOutAdapter (fase 5, sse-multipod-fanout §7) para
 * que tanto la entrega local como el publisher de fanout Redis compartan el mismo
 * formato de evento: {id, userId, channel, priority, subject, body}.
 *
 * Serializado con Jackson 3 (sustituye al String.format + escape manual del MVP,
 * que no escapaba el subject ni los caracteres de control): cualquier contenido
 * — comillas, saltos de linea, tildes — produce JSON valido para el cliente web.
 */
public final class SseEventPayloads {

    private static final JsonMapper MAPPER = JsonMapper.builder().build();

    private SseEventPayloads() {
    }

    public static String of(Notification notification) {
        ObjectNode payload = MAPPER.createObjectNode();
        payload.put("id", notification.getId().toString());
        payload.put("userId", notification.getUserId().toString());
        payload.put("channel", notification.getChannel().channelType());
        payload.put("priority", notification.getPriority().name());
        payload.put("subject", notification.getContent().subject() != null
                ? notification.getContent().subject() : "");
        payload.put("body", notification.getContent().body());
        return MAPPER.writeValueAsString(payload);
    }
}
