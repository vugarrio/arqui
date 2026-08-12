package es.ugarrio.arqui.notification.persistence.output;

import es.ugarrio.arqui.notification.domain.model.Notification;
import es.ugarrio.arqui.notification.domain.model.NotificationId;
import es.ugarrio.arqui.notification.output.NotificationSaver;
import es.ugarrio.arqui.notification.persistence.entity.NotificationEntity;
import es.ugarrio.arqui.notification.persistence.mapper.NotificationPersistenceMapper;
import es.ugarrio.arqui.notification.persistence.repository.SpringDataNotificationRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * Adaptador de salida que implementa el puerto NotificationSaver.
 * Traduce entre el aggregate de dominio y la entidad Spring Data JDBC.
 *
 * Generación de UUID v7:
 * - El dominio crea la notificación con id=null (no le corresponde asignarlo).
 * - Este adapter genera el UUID v7 (time-ordered) antes de persistir.
 * - La entidad implementa Persistable: isNew=true → INSERT, isNew=false → UPDATE.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class JdbcNotificationSaver implements NotificationSaver {

    private final SpringDataNotificationRepository repository;
    private final NotificationPersistenceMapper mapper;

    @Override
    public Notification save(Notification notification) {
        boolean isNew = notification.getId() == null;

        if (isNew) {
            // UUID v7: time-ordered, eficiente en índices B-tree
            notification.setId(NotificationId.generate());
        }

        NotificationEntity entity = mapper.toEntity(notification);
        entity.setNew(isNew);

        NotificationEntity saved = repository.save(entity);
        log.debug("Notificacion {} con id={}, status={}",
                isNew ? "creada" : "actualizada", saved.getId(), saved.getStatus());

        return mapper.toDomain(saved);
    }
}
