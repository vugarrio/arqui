package com.empresa.notification.persistence.output;

import com.empresa.notification.domain.model.Notification;
import com.empresa.notification.domain.model.NotificationId;
import com.empresa.notification.domain.model.UserId;
import com.empresa.notification.output.FindNotificationOutPort;
import com.empresa.notification.persistence.mapper.NotificationPersistenceMapper;
import com.empresa.notification.persistence.repository.NotificationPersistenceRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;

/**
 * Adaptador de salida que implementa el puerto FindNotificationOutPort.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class FindNotificationOutAdapter implements FindNotificationOutPort {

    private final NotificationPersistenceRepository repository;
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
