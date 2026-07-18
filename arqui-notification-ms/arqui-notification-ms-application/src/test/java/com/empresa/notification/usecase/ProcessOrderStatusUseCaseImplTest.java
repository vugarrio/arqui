package com.empresa.notification.usecase;

import com.empresa.notification.domain.model.Notification;
import com.empresa.notification.domain.model.NotificationChannel;
import com.empresa.notification.domain.model.NotificationPriority;
import com.empresa.notification.domain.model.NotificationStatus;
import com.empresa.notification.output.ProcessedEventOutPort;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Dobles a mano (sin Mockito), espejo de ProcessOrderPaidUseCaseImplTest:
 * el caso de uso solo orquesta puertos.
 */
class ProcessOrderStatusUseCaseImplTest {

    private final Set<UUID> processed = new HashSet<>();
    private final ProcessedEventOutPort processedPort = new ProcessedEventOutPort() {
        @Override
        public boolean alreadyProcessed(UUID eventId) {
            return processed.contains(eventId);
        }

        @Override
        public void markProcessed(UUID eventId) {
            processed.add(eventId);
        }
    };

    private SendNotificationCommand sentCommand;
    private NotificationStatus statusToReturn = new NotificationStatus.Sent(Instant.now());
    private final SendNotificationUseCase sendUseCase = command -> {
        sentCommand = command;
        var notification = Notification.create(command.userId(), command.channel(),
                command.priority(), command.content(), command.recipient());
        if (statusToReturn instanceof NotificationStatus.Sent sent) {
            notification.markAsSent(sent.at());
        } else if (statusToReturn instanceof NotificationStatus.Failed failed) {
            notification.markAsFailed(failed.reason());
        }
        return notification;
    };

    private final ProcessOrderStatusUseCaseImpl useCase =
            new ProcessOrderStatusUseCaseImpl(processedPort, sendUseCase);

    private static ProcessOrderStatusCommand command(UUID eventId,
                                                     ProcessOrderStatusCommand.Milestone milestone) {
        return new ProcessOrderStatusCommand(eventId, UUID.randomUUID(), UUID.randomUUID(),
                Instant.now(), milestone);
    }

    @Test
    @DisplayName("SHIPPED: genera push por canal WEB al userId con prioridad NORMAL y marca procesado")
    void generaNotificacionWebParaShipped() {
        var cmd = command(UUID.randomUUID(), ProcessOrderStatusCommand.Milestone.SHIPPED);

        var result = useCase.process(cmd);

        assertThat(result).isEqualTo(ProcessOrderStatusUseCase.Result.PROCESSED);
        assertThat(processed).contains(cmd.eventId());
        assertThat(sentCommand.channel())
                .isEqualTo(new NotificationChannel.Web(cmd.userId().toString()));
        assertThat(sentCommand.priority()).isEqualTo(NotificationPriority.NORMAL);
        assertThat(sentCommand.recipient().value()).isEqualTo(cmd.userId().toString());
        assertThat(sentCommand.userId().id()).isEqualTo(cmd.userId());
        assertThat(sentCommand.content().subject()).isEqualTo("Pedido enviado");
    }

    @Test
    @DisplayName("DELIVERED: genera push por canal WEB al userId y marca procesado")
    void generaNotificacionWebParaDelivered() {
        var cmd = command(UUID.randomUUID(), ProcessOrderStatusCommand.Milestone.DELIVERED);

        var result = useCase.process(cmd);

        assertThat(result).isEqualTo(ProcessOrderStatusUseCase.Result.PROCESSED);
        assertThat(processed).contains(cmd.eventId());
        assertThat(sentCommand.channel())
                .isEqualTo(new NotificationChannel.Web(cmd.userId().toString()));
        assertThat(sentCommand.content().subject()).isEqualTo("Pedido entregado");
    }

    @Test
    @DisplayName("eventId ya procesado: no-op, no envía nada")
    void duplicadoEsNoOp() {
        var cmd = command(UUID.randomUUID(), ProcessOrderStatusCommand.Milestone.SHIPPED);
        processed.add(cmd.eventId());

        assertThat(useCase.process(cmd)).isEqualTo(ProcessOrderStatusUseCase.Result.DUPLICATE);
        assertThat(sentCommand).isNull();
    }

    @Test
    @DisplayName("canal FAILED: lanza SIN marcar procesado (el consumer reintenta/DLQ)")
    void canalFailedNoMarcaYLanza() {
        var cmd = command(UUID.randomUUID(), ProcessOrderStatusCommand.Milestone.DELIVERED);
        statusToReturn = new NotificationStatus.Failed("Redis caido");

        assertThatThrownBy(() -> useCase.process(cmd))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Redis caido");
        assertThat(processed).doesNotContain(cmd.eventId());
    }
}
