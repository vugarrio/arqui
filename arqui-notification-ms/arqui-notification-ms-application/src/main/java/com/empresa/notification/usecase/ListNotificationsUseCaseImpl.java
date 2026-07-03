package com.empresa.notification.usecase;

import com.empresa.notification.domain.model.Notification;
import com.empresa.notification.domain.model.UserId;
import com.empresa.notification.output.FindNotificationOutPort;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class ListNotificationsUseCaseImpl implements ListNotificationsUseCase {

    private final FindNotificationOutPort findPort;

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
