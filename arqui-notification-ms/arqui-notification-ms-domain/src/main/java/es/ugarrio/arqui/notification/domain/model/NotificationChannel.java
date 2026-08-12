package es.ugarrio.arqui.notification.domain.model;

/**
 * Sealed interface que modela los canales de envio disponibles.
 * Java 25: el compilador garantiza exhaustividad en pattern matching.
 *
 * Uso tipico en switch:
 *   switch (channel) {
 *       case NotificationChannel.Email e -> emailPort.send(notification);
 *       case NotificationChannel.Sms s   -> smsPort.send(notification);
 *       case NotificationChannel.Web w   -> webPort.push(notification);
 *   }
 */
public sealed interface NotificationChannel
        permits NotificationChannel.Email,
                NotificationChannel.Sms,
                NotificationChannel.Web {

    /** Canal Email: el valor es la direccion de correo */
    record Email(String address) implements NotificationChannel {
        public Email {
            if (address == null || address.isBlank()) {
                throw new IllegalArgumentException("La direccion de email no puede estar vacia");
            }
        }
    }

    /** Canal SMS: el valor es el numero de telefono en formato E.164 */
    record Sms(String phone) implements NotificationChannel {
        public Sms {
            if (phone == null || phone.isBlank()) {
                throw new IllegalArgumentException("El numero de telefono no puede estar vacio");
            }
        }
    }

    /** Canal Web (SSE): el valor es el userId del usuario conectado */
    record Web(String userId) implements NotificationChannel {
        public Web {
            if (userId == null || userId.isBlank()) {
                throw new IllegalArgumentException("El userId para canal Web no puede estar vacio");
            }
        }
    }

    /** Devuelve la representacion textual del tipo de canal para persistencia */
    default String channelType() {
        return switch (this) {
            case Email ignored -> "EMAIL";
            case Sms ignored   -> "SMS";
            case Web ignored   -> "WEB";
        };
    }
}
