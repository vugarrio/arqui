package com.empresa.notification.usecase;

import com.empresa.notification.domain.exception.NotificationNotFoundException;
import com.empresa.notification.domain.model.Notification;
import com.empresa.notification.domain.model.NotificationId;
import com.empresa.notification.output.FindNotificationOutPort;
import com.empresa.notification.output.SaveNotificationOutPort;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Instant;

@Slf4j
@Service
@RequiredArgsConstructor
public class MarkNotificationAsReadUseCaseImpl implements MarkNotificationAsReadUseCase {

    private final FindNotificationOutPort findPort;
    private final SaveNotificationOutPort savePort;

    @Override
    public Notification markAsRead(NotificationId id) {
        log.info("Marcando notificacion {} como leida", id);

        Notification notification = findPort.findById(id)
                .orElseThrow(() -> new NotificationNotFoundException(id));

        notification.markAsRead(Instant.now());

        return savePort.save(notification);
    }
}
