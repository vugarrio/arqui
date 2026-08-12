package es.ugarrio.arqui.notification.persistence.output;

import es.ugarrio.arqui.notification.domain.model.Notification;
import es.ugarrio.arqui.notification.domain.model.NotificationId;
import es.ugarrio.arqui.notification.domain.model.UserId;
import es.ugarrio.arqui.notification.output.NotificationFinder;
import es.ugarrio.arqui.notification.persistence.mapper.NotificationPersistenceMapper;
import es.ugarrio.arqui.notification.persistence.repository.SpringDataNotificationRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;

/**
 * Adaptador de salida que implementa el puerto NotificationFinder.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class JdbcNotificationFinder implements NotificationFinder {

    private final SpringDataNotificationRepository repository;
    private final NotificationPersistenceMapper mapper;

    @Override
    public Optional<Notification> findById(NotificationId id) {
        return repository.findById(id.id())
                .map(mapper::toDomain);
    }

    @Override
    public List<Notification> findByUserId(UserId userId, int page, int size, String channel, String status) {
        int offset = page * size;
        return repository.findByUserIdWithFilters(userId.id(), channel, status, size, offset)
                .stream()
                .map(mapper::toDomain)
                .toList();
    }

    @Override
    public long countByUserId(UserId userId, String channel, String status) {
        return repository.countByUserIdWithFilters(userId.id(), channel, status);
    }
}
