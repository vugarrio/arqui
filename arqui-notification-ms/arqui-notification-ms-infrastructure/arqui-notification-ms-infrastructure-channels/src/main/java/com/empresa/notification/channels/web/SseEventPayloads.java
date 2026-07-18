package com.empresa.notification.channels.web;

import com.empresa.notification.domain.model.Notification;

/**
 * Construccion del payload JSON de los eventos SSE de notificaciones.
 *
 * Extraido de WebSseNotificationOutAdapter (fase 5, sse-multipod-fanout §7) para
 * que tanto la entrega local como el futuro publisher de fanout compartan el
 * mismo formato de evento.
 *
 * En produccion se recomienda usar ObjectMapper para serializar un DTO.
 */
public final class SseEventPayloads {

    private SseEventPayloads() {
    }

    public static String of(Notification notification) {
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

    private static String escapeJson(String value) {
        if (value == null) return "";
        return value.replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\n", "\\n")
                .replace("\r", "\\r");
    }
}
