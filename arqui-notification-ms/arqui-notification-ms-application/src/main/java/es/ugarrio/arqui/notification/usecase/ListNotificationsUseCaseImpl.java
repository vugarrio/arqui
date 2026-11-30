package es.ugarrio.arqui.notification.usecase;

import es.ugarrio.arqui.notification.domain.model.Notification;
import es.ugarrio.arqui.notification.domain.model.UserId;
import es.ugarrio.arqui.notification.output.NotificationFinder;
import lombok.extern.slf4j.Slf4j;

import java.util.List;

@Slf4j
public class ListNotificationsUseCaseImpl implements ListNotificationsUseCase {

    private final NotificationFinder findPort;

    public ListNotificationsUseCaseImpl(NotificationFinder findPort) {
        this.findPort = findPort;
    }

    @Override
    public NotificationPage list(ListNotificationsQuery query) {
        log.debug("Listando notificaciones para userId {} - pagina {}, size {}",
                query.userId(), query.page(), query.size());

        UserId userId = UserId.of(query.userId());

        List<Notification> content = findPort.findByUserId(
                userId, query.page(), query.size(), query.channel(), query.status());

        long totalElements = findPort.countByUserId(userId, query.channel(), query.status());

        return NotificationPage.of(content, query.page(), query.size(), totalElements);
    }
}
