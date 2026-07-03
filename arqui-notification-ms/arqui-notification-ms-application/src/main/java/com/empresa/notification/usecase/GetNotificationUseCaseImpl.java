package com.empresa.notification.usecase;

import com.empresa.notification.domain.model.Notification;
import com.empresa.notification.domain.model.NotificationId;
import com.empresa.notification.output.FindNotificationOutPort;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.Optional;

@Slf4j
@Service
@RequiredArgsConstructor
public class GetNotificationUseCaseImpl implements GetNotificationUseCase {

    private final FindNotificationOutPort findPort;

    @Override
    public Optional<Notification> findById(NotificationId id) {
        log.debug("Buscando notificacion con id {}", id);
        return findPort.findById(id);
    }
}
