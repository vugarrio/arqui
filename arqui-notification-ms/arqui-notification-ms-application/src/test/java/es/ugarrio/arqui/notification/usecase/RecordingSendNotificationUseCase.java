package es.ugarrio.arqui.notification.usecase;

import es.ugarrio.arqui.notification.domain.model.Notification;
import es.ugarrio.arqui.notification.domain.model.NotificationStatus;

import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/**
 * Doble a mano compartido de SendNotificationUseCase (sin Mockito): captura todos los
 * commands enviados y devuelve una Notification en el estado configurado.
 *
 * Por defecto responde Sent; con {@link #alwaysReturn} se fija otro estado para todas
 * las llamadas, y con {@link #returnInOrder} se encolan estados por llamada (agotada
 * la cola, cae al estado por defecto) — necesario cuando un caso de uso hace varios
 * sends con resultados distintos (email OK + web KO).
 */
final class RecordingSendNotificationUseCase implements SendNotificationUseCase {

    private final List<SendNotificationCommand> commands = new ArrayList<>();
    private final Deque<NotificationStatus> nextStatuses = new ArrayDeque<>();
    private NotificationStatus defaultStatus = new NotificationStatus.Sent(Instant.now());

    /** Estado devuelto en todas las llamadas sin estado encolado. */
    void alwaysReturn(NotificationStatus status) {
        this.defaultStatus = status;
    }

    /** Encola estados a devolver en orden, uno por llamada. */
    void returnInOrder(NotificationStatus... statuses) {
        nextStatuses.addAll(List.of(statuses));
    }

    @Override
    public Notification send(SendNotificationCommand command) {
        commands.add(command);
        var status = nextStatuses.isEmpty() ? defaultStatus : nextStatuses.poll();
        var notification = Notification.create(command.userId(), command.channel(),
                command.priority(), command.content(), command.recipient());
        if (status instanceof NotificationStatus.Sent sent) {
            notification.markAsSent(sent.at());
        } else if (status instanceof NotificationStatus.Failed failed) {
            notification.markAsFailed(failed.reason());
        }
        return notification;
    }

    /** Commands capturados en orden de llamada. */
    List<SendNotificationCommand> commands() {
        return commands;
    }
}
