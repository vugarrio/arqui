package es.ugarrio.arqui.notification.usecase;

import es.ugarrio.arqui.notification.domain.exception.NotificationNotFoundException;
import es.ugarrio.arqui.notification.domain.model.Notification;
import es.ugarrio.arqui.notification.domain.model.NotificationId;
import es.ugarrio.arqui.notification.output.NotificationFinder;
import es.ugarrio.arqui.notification.output.NotificationSaver;
import lombok.extern.slf4j.Slf4j;

import java.time.Instant;

@Slf4j
public class MarkNotificationAsReadUseCaseImpl implements MarkNotificationAsReadUseCase {

    private final NotificationFinder findPort;
    private final NotificationSaver savePort;

    public MarkNotificationAsReadUseCaseImpl(NotificationFinder findPort, NotificationSaver savePort) {
        this.findPort = findPort;
        this.savePort = savePort;
    }

    @Override
    public Notification markAsRead(NotificationId id) {
        log.info("Marcando notificacion {} como leida", id);

        Notification notification = findPort.findById(id)
                .orElseThrow(() -> new NotificationNotFoundException(id));

        notification.markAsRead(Instant.now());

        return savePort.save(notification);
    }
}
