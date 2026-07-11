package com.empresa.notification.usecase;

import com.empresa.notification.domain.model.Notification;
import com.empresa.notification.domain.model.NotificationChannel;
import com.empresa.notification.domain.model.NotificationPriority;
import com.empresa.notification.domain.model.NotificationStatus;
import com.empresa.notification.domain.model.RecipientContact;
import com.empresa.notification.domain.model.UserId;
import com.empresa.notification.output.ProcessedEventOutPort;
import com.empresa.notification.output.UserDirectoryOutPort;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Dobles a mano (sin Mockito): el caso de uso solo orquesta puertos.
 */
class ProcessOrderPaidUseCaseImplTest {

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

    private static ProcessOrderPaidCommand command(UUID eventId) {
        var eur = new ProcessOrderPaidCommand.Amount(new BigDecimal("9.90"), "EUR");
        return new ProcessOrderPaidCommand(eventId, UUID.randomUUID(), UUID.randomUUID(),
                Instant.now(), eur, eur,
                List.of(new ProcessOrderPaidCommand.TaxLine(BigDecimal.TEN, eur, eur)),
                List.of(new ProcessOrderPaidCommand.Line("SKU", "Ebook", "DIGITAL", 1, eur, "ref")));
    }

    private ProcessOrderPaidUseCaseImpl useCase(UserDirectoryOutPort directory) {
        return new ProcessOrderPaidUseCaseImpl(processedPort, directory, sendUseCase);
    }

    @Test
    @DisplayName("flujo feliz: resuelve email, envía por canal EMAIL con prioridad HIGH y marca procesado")
    void happyPath() {
        var eventId = UUID.randomUUID();
        var useCase = useCase(id -> Optional.of(new RecipientContact("ada@empresa.com")));

        var result = useCase.process(command(eventId));

        assertThat(result).isEqualTo(ProcessOrderPaidUseCase.Result.PROCESSED);
        assertThat(processed).contains(eventId);
        assertThat(sentCommand.channel()).isEqualTo(new NotificationChannel.Email("ada@empresa.com"));
        assertThat(sentCommand.priority()).isEqualTo(NotificationPriority.HIGH);
        assertThat(sentCommand.recipient().value()).isEqualTo("ada@empresa.com");
    }

    @Test
    @DisplayName("eventId ya procesado: no-op, no envía nada")
    void duplicateIsNoOp() {
        var eventId = UUID.randomUUID();
        processed.add(eventId);
        var useCase = useCase(id -> Optional.of(new RecipientContact("ada@empresa.com")));

        assertThat(useCase.process(command(eventId))).isEqualTo(ProcessOrderPaidUseCase.Result.DUPLICATE);
        assertThat(sentCommand).isNull();
    }

    @Test
    @DisplayName("usuario inexistente: no-entregable definitivo, se marca procesado sin enviar")
    void unknownRecipientIsMarkedProcessed() {
        var eventId = UUID.randomUUID();
        var useCase = useCase(id -> Optional.empty());

        assertThat(useCase.process(command(eventId))).isEqualTo(ProcessOrderPaidUseCase.Result.RECIPIENT_UNKNOWN);
        assertThat(processed).contains(eventId);
        assertThat(sentCommand).isNull();
    }

    @Test
    @DisplayName("canal FAILED: lanza SIN marcar procesado (el consumer reintenta/DLQ)")
    void failedChannelThrowsWithoutMarking() {
        var eventId = UUID.randomUUID();
        statusToReturn = new NotificationStatus.Failed("SMTP caido");
        var useCase = useCase(id -> Optional.of(new RecipientContact("ada@empresa.com")));

        assertThatThrownBy(() -> useCase.process(command(eventId)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("SMTP caido");
        assertThat(processed).doesNotContain(eventId);
    }
}
