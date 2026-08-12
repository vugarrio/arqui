package es.ugarrio.arqui.notification.usecase;

import es.ugarrio.arqui.notification.domain.model.Notification;
import es.ugarrio.arqui.notification.domain.model.NotificationId;
import es.ugarrio.arqui.notification.output.NotificationFinder;
import lombok.extern.slf4j.Slf4j;

import java.util.Optional;

@Slf4j
public class GetNotificationUseCaseImpl implements GetNotificationUseCase {

    private final NotificationFinder findPort;

    public GetNotificationUseCaseImpl(NotificationFinder findPort) {
        this.findPort = findPort;
    }

    @Override
    public Optional<Notification> findById(NotificationId id) {
        log.debug("Buscando notificacion con id {}", id);
        return findPort.findById(id);
    }
}
