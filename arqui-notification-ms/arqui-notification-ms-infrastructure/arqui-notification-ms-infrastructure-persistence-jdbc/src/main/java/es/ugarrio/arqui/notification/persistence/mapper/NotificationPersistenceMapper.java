package es.ugarrio.arqui.notification.persistence.mapper;

import es.ugarrio.arqui.notification.domain.model.Notification;
import es.ugarrio.arqui.notification.domain.model.NotificationChannel;
import es.ugarrio.arqui.notification.domain.model.NotificationContent;
import es.ugarrio.arqui.notification.domain.model.NotificationId;
import es.ugarrio.arqui.notification.domain.model.NotificationPriority;
import es.ugarrio.arqui.notification.domain.model.NotificationStatus;
import es.ugarrio.arqui.notification.domain.model.RecipientContact;
import es.ugarrio.arqui.notification.domain.model.UserId;
import es.ugarrio.arqui.notification.persistence.entity.NotificationEntity;
import org.mapstruct.Mapper;

/**
 * Mapper MapStruct entre el aggregate Notification y NotificationEntity.
 *
 * La asimetria entre sealed interfaces (domain) y Strings (entity) requiere
 * metodos de conversion explicitos. MapStruct invoca los metodos default
 * con la firma correcta automaticamente.
 */
@Mapper(componentModel = "spring")
public interface NotificationPersistenceMapper {

    /**
     * Convierte el aggregate de dominio a entidad de persistencia.
     */
    default NotificationEntity toEntity(Notification notification) {
        if (notification == null) return null;

        return NotificationEntity.builder()
                .id(notification.getId() != null ? notification.getId().id() : null)
                .userId(notification.getUserId().id())
                .channel(notification.getChannel().channelType())
                .status(notification.getStatus().statusType())
                .priority(notification.getPriority().name())
                .subject(notification.getContent().subject())
                .body(notification.getContent().body())
                .recipient(notification.getRecipient().value())
                .createdAt(notification.getCreatedAt())
                .sentAt(notification.getSentAt())
                .readAt(notification.getReadAt())
                .build();
    }

    /**
     * Reconstruye el aggregate de dominio desde la entidad de persistencia.
     * La reconstruccion no pasa por el factory method Notification.create()
     * porque ese es solo para notificaciones nuevas.
     */
    default Notification toDomain(NotificationEntity entity) {
        if (entity == null) return null;

        NotificationChannel channel = parseChannel(entity.getChannel(), entity.getRecipient());
        NotificationStatus status = parseStatus(entity.getStatus(), entity.getSentAt(), entity.getReadAt());

        return new Notification(
                NotificationId.of(entity.getId()),
                UserId.of(entity.getUserId()),
                channel,
                status,
                NotificationPriority.valueOf(entity.getPriority()),
                new NotificationContent(entity.getSubject(), entity.getBody()),
                RecipientContact.of(entity.getRecipient()),
                entity.getCreatedAt(),
                entity.getSentAt(),
                entity.getReadAt()
        );
    }

    /**
     * Reconstruye el canal desde los valores persistidos.
     * El valor de recipient actua como discriminador del tipo concreto.
     */
    default NotificationChannel parseChannel(String channelType, String recipient) {
        return switch (channelType) {
            case "EMAIL" -> new NotificationChannel.Email(recipient);
            case "SMS"   -> new NotificationChannel.Sms(recipient);
            case "WEB"   -> new NotificationChannel.Web(recipient);
            default -> throw new IllegalArgumentException("Canal desconocido: " + channelType);
        };
    }

    /**
     * Reconstruye el estado desde los valores persistidos.
     * Los instantes opcionales se usan para los estados Sent y Read.
     */
    default NotificationStatus parseStatus(String statusType, java.time.Instant sentAt, java.time.Instant readAt) {
        return switch (statusType) {
            case "PENDING" -> new NotificationStatus.Pending();
            case "SENT"    -> new NotificationStatus.Sent(sentAt);
            case "FAILED"  -> new NotificationStatus.Failed("Fallo registrado");
            case "READ"    -> new NotificationStatus.Read(readAt);
            default -> throw new IllegalArgumentException("Estado desconocido: " + statusType);
        };
    }
}
