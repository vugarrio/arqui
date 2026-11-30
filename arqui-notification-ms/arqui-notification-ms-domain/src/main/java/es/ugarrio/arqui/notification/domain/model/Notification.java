package es.ugarrio.arqui.notification.domain.model;

import java.time.Instant;

/**
 * Aggregate Root del bounded context de Notificaciones.
 *
 * Decisiones de diseno:
 * - Clase mutable (no record) porque el ciclo de vida requiere transiciones de estado.
 * - Metodos de dominio encapsulan las transiciones validas y generan los eventos correspondientes.
 * - Sin dependencias de framework: Java puro para maxima portabilidad y testabilidad.
 * - Lombok excluido intencionalmente en este modulo: getters/setters explicitos.
 */
public class Notification {

    private NotificationId id;
    private UserId userId;
    private NotificationChannel channel;
    private NotificationStatus status;
    private NotificationPriority priority;
    private NotificationContent content;
    private RecipientContact recipient;
    private Instant createdAt;
    private Instant sentAt;
    private Instant readAt;

    /** Constructor completo para reconstruccion desde persistencia */
    public Notification(
            NotificationId id,
            UserId userId,
            NotificationChannel channel,
            NotificationStatus status,
            NotificationPriority priority,
            NotificationContent content,
            RecipientContact recipient,
            Instant createdAt,
            Instant sentAt,
            Instant readAt) {
        this.id = id;
        this.userId = userId;
        this.channel = channel;
        this.status = status;
        this.priority = priority;
        this.content = content;
        this.recipient = recipient;
        this.createdAt = createdAt;
        this.sentAt = sentAt;
        this.readAt = readAt;
    }

    /**
     * Factory method para crear una nueva notificacion en estado Pending.
     * Es el unico punto de entrada para notificaciones nuevas.
     */
    public static Notification create(
            UserId userId,
            NotificationChannel channel,
            NotificationPriority priority,
            NotificationContent content,
            RecipientContact recipient) {

        if (userId == null) throw new IllegalArgumentException("userId es obligatorio");
        if (channel == null) throw new IllegalArgumentException("channel es obligatorio");
        if (priority == null) throw new IllegalArgumentException("priority es obligatorio");
        if (content == null) throw new IllegalArgumentException("content es obligatorio");
        if (recipient == null) throw new IllegalArgumentException("recipient es obligatorio");

        return new Notification(
                null,   // ID asignado por el adapter (UUID v7) antes del INSERT
                userId,
                channel,
                new NotificationStatus.Pending(),
                priority,
                content,
                recipient,
                Instant.now(),
                null,
                null
        );
    }

    /**
     * Transicion de estado: Pending -> Sent.
     * Registra el instante de envio.
     */
    public void markAsSent(Instant sentAt) {
        if (!(this.status instanceof NotificationStatus.Pending)) {
            throw new IllegalStateException(
                    "Solo se puede marcar como enviada una notificacion Pending. Estado actual: " + this.status.statusType());
        }
        this.status = new NotificationStatus.Sent(sentAt);
        this.sentAt = sentAt;
    }

    /**
     * Transicion de estado: Pending -> Failed.
     * Registra el motivo del fallo.
     */
    public void markAsFailed(String reason) {
        if (!(this.status instanceof NotificationStatus.Pending)) {
            throw new IllegalStateException(
                    "Solo se puede marcar como fallida una notificacion Pending. Estado actual: " + this.status.statusType());
        }
        this.status = new NotificationStatus.Failed(reason);
    }

    /**
     * Transicion de estado: Sent -> Read.
     * Solo aplica al canal WEB via SSE.
     */
    public void markAsRead(Instant readAt) {
        if (!(this.status instanceof NotificationStatus.Sent)) {
            throw new IllegalStateException(
                    "Solo se puede marcar como leida una notificacion Sent. Estado actual: " + this.status.statusType());
        }
        if (!(this.channel instanceof NotificationChannel.Web)) {
            throw new IllegalStateException(
                    "Solo las notificaciones WEB pueden marcarse como leidas");
        }
        this.status = new NotificationStatus.Read(readAt);
        this.readAt = readAt;
    }

    // --- Getters ---

    public NotificationId getId() { return id; }
    public UserId getUserId() { return userId; }
    public NotificationChannel getChannel() { return channel; }
    public NotificationStatus getStatus() { return status; }
    public NotificationPriority getPriority() { return priority; }
    public NotificationContent getContent() { return content; }
    public RecipientContact getRecipient() { return recipient; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getSentAt() { return sentAt; }
    public Instant getReadAt() { return readAt; }

    // --- Setter de id para cuando se asigna despues de persistencia ---
    public void setId(NotificationId id) { this.id = id; }
}
