package es.ugarrio.arqui.notification.domain.model;

import java.time.Instant;

/**
 * Sealed interface que modela el ciclo de vida de una notificacion.
 * Cada estado es un record inmutable que puede llevar datos propios.
 *
 * Transiciones validas:
 *   Pending -> Sent | Failed
 *   Sent    -> Read (solo canal WEB)
 *
 * El compilador Java 25 impone exhaustividad en pattern matching sobre este tipo.
 */
public sealed interface NotificationStatus
        permits NotificationStatus.Pending,
                NotificationStatus.Sent,
                NotificationStatus.Failed,
                NotificationStatus.Read {

    /** Estado inicial: pendiente de envio */
    record Pending() implements NotificationStatus {}

    /** Enviada correctamente al canal externo */
    record Sent(Instant at) implements NotificationStatus {
        public Sent {
            if (at == null) {
                throw new IllegalArgumentException("El instante de envio no puede ser nulo");
            }
        }
    }

    /** Fallo en el envio con motivo documentado */
    record Failed(String reason) implements NotificationStatus {
        public Failed {
            if (reason == null || reason.isBlank()) {
                throw new IllegalArgumentException("El motivo del fallo no puede estar vacio");
            }
        }
    }

    /** Leida por el destinatario (solo aplica al canal WEB via SSE) */
    record Read(Instant at) implements NotificationStatus {
        public Read {
            if (at == null) {
                throw new IllegalArgumentException("El instante de lectura no puede ser nulo");
            }
        }
    }

    /** Representacion textual para persistencia */
    default String statusType() {
        return switch (this) {
            case Pending ignored  -> "PENDING";
            case Sent ignored     -> "SENT";
            case Failed ignored   -> "FAILED";
            case Read ignored     -> "READ";
        };
    }
}
