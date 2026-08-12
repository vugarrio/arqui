package es.ugarrio.arqui.notification.rest.mapper;

import es.ugarrio.arqui.notification.domain.model.Notification;
import es.ugarrio.arqui.notification.domain.model.NotificationChannel;
import es.ugarrio.arqui.notification.domain.model.NotificationContent;
import es.ugarrio.arqui.notification.domain.model.NotificationPriority;
import es.ugarrio.arqui.notification.domain.model.RecipientContact;
import es.ugarrio.arqui.notification.domain.model.UserId;
import es.ugarrio.arqui.notification.rest.model.NotificationResponse;
import es.ugarrio.arqui.notification.rest.model.SendNotificationRequest;
import es.ugarrio.arqui.notification.usecase.SendNotificationCommand;
import org.mapstruct.Mapper;

import java.time.ZoneOffset;

/**
 * Mapper MapStruct entre DTOs REST (generados por OpenAPI) y objetos de dominio/comando.
 *
 * Se implementan metodos default en lugar de mappings declarativos porque la
 * asimetria entre DTOs planos (OpenAPI) y Value Objects con sealed interfaces
 * (dominio) hace que los mapeos automaticos de MapStruct no sean aplicables.
 *
 * La interfaz lleva @Mapper para que MapStruct la registre como bean Spring
 * y pueda ser inyectada por el controller. Los metodos default garantizan
 * que MapStruct no intente generar mapeos automaticos — toda la logica es explicita.
 */
@Mapper(componentModel = "spring")
public interface NotificationRestMapper {

    /**
     * Convierte el DTO de request en el comando de aplicacion.
     * Los campos planos del DTO se transforman en Value Objects del dominio.
     *
     * @param request DTO generado por OpenAPI, nunca nulo en la practica (validacion Bean)
     * @return comando listo para el caso de uso
     */
    default SendNotificationCommand toCommand(SendNotificationRequest request) {
        if (request == null) return null;

        UserId userId = UserId.of(request.getUserId());
        NotificationChannel channel = toChannel(request.getChannel(), request.getRecipientContact());

        // getPriority().getValue() devuelve el literal del enum: "CRITICAL", "HIGH", etc.
        NotificationPriority priority = NotificationPriority.valueOf(
                request.getPriority().getValue());

        NotificationContent content = new NotificationContent(request.getSubject(), request.getBody());
        RecipientContact recipient = RecipientContact.of(request.getRecipientContact());

        return new SendNotificationCommand(userId, channel, priority, content, recipient);
    }

    /**
     * Convierte el aggregate Notification al DTO de respuesta plano.
     * Los campos opcionales (sentAt, readAt) se mapean a null si no existen.
     *
     * @param notification aggregate de dominio
     * @return DTO generado por OpenAPI listo para serializar
     */
    default NotificationResponse toResponse(Notification notification) {
        if (notification == null) return null;

        NotificationResponse response = new NotificationResponse();
        response.setId(notification.getId().id());
        response.setUserId(notification.getUserId().id());

        // Los enums de respuesta generados por OpenAPI aceptan el nombre literal del enum
        response.setChannel(NotificationResponse.ChannelEnum.valueOf(
                notification.getChannel().channelType()));
        response.setStatus(NotificationResponse.StatusEnum.valueOf(
                notification.getStatus().statusType()));
        response.setPriority(NotificationResponse.PriorityEnum.valueOf(
                notification.getPriority().name()));

        response.setSubject(notification.getContent().subject());
        response.setBody(notification.getContent().body());
        response.setRecipientContact(notification.getRecipient().value());

        response.setCreatedAt(notification.getCreatedAt() != null
                ? notification.getCreatedAt().atOffset(ZoneOffset.UTC)
                : null);
        response.setSentAt(notification.getSentAt() != null
                ? notification.getSentAt().atOffset(ZoneOffset.UTC)
                : null);
        response.setReadAt(notification.getReadAt() != null
                ? notification.getReadAt().atOffset(ZoneOffset.UTC)
                : null);

        return response;
    }

    /**
     * Construye el NotificationChannel sellado correcto segun el tipo enumerado y el contacto.
     * El valor de contacto actua como discriminador de contenido segun el canal:
     * EMAIL -> direccion de correo, SMS -> telefono E.164, WEB -> userId.
     */
    default NotificationChannel toChannel(SendNotificationRequest.ChannelEnum channelEnum, String contact) {
        if (channelEnum == null) return null;
        return switch (channelEnum) {
            case EMAIL -> new NotificationChannel.Email(contact);
            case SMS   -> new NotificationChannel.Sms(contact);
            case WEB   -> new NotificationChannel.Web(contact);
        };
    }
}
