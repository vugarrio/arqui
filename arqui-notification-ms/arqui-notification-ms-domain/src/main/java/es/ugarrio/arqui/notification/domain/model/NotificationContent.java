package es.ugarrio.arqui.notification.domain.model;

/**
 * Value Object que encapsula el contenido de una notificacion.
 * El subject es opcional (SMS no lo requiere). El body es obligatorio.
 */
public record NotificationContent(String subject, String body) {

    public NotificationContent {
        if (body == null || body.isBlank()) {
            throw new IllegalArgumentException("El body de la notificacion no puede estar vacio");
        }
        if (body.length() > 10_000) {
            throw new IllegalArgumentException("El body excede el limite de 10.000 caracteres");
        }
        if (subject != null && subject.length() > 255) {
            throw new IllegalArgumentException("El subject excede el limite de 255 caracteres");
        }
    }

    public static NotificationContent of(String subject, String body) {
        return new NotificationContent(subject, body);
    }

    public static NotificationContent bodyOnly(String body) {
        return new NotificationContent(null, body);
    }
}
