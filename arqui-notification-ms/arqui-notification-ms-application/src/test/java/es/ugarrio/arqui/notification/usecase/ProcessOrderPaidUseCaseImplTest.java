package es.ugarrio.arqui.notification.usecase;

import es.ugarrio.arqui.notification.domain.model.NotificationChannel;
import es.ugarrio.arqui.notification.domain.model.NotificationPriority;
import es.ugarrio.arqui.notification.domain.model.NotificationStatus;
import es.ugarrio.arqui.notification.domain.model.RecipientContact;
import es.ugarrio.arqui.notification.output.ProcessedEventRepository;
import es.ugarrio.arqui.notification.output.UserDirectory;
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
    private final ProcessedEventRepository processedPort = new ProcessedEventRepository() {
        @Override
        public boolean alreadyProcessed(UUID eventId) {
            return processed.contains(eventId);
        }

        @Override
        public void markProcessed(UUID eventId) {
            processed.add(eventId);
        }
    };

    private final RecordingSendNotificationUseCase sendUseCase = new RecordingSendNotificationUseCase();

    private static ProcessOrderPaidCommand command(UUID eventId) {
        var eur = new ProcessOrderPaidCommand.Amount(new BigDecimal("9.90"), "EUR");
        return new ProcessOrderPaidCommand(eventId, UUID.randomUUID(), UUID.randomUUID(),
                Instant.now(), eur, eur,
                List.of(new ProcessOrderPaidCommand.TaxLine(BigDecimal.TEN, eur, eur)),
                List.of(new ProcessOrderPaidCommand.Line("SKU", "Ebook", "DIGITAL", 1, eur, "ref")));
    }

    private ProcessOrderPaidUseCaseImpl useCase(UserDirectory directory) {
        return useCase(directory, sendUseCase);
    }

    private ProcessOrderPaidUseCaseImpl useCase(UserDirectory directory,
                                                SendNotificationUseCase sender) {
        return new ProcessOrderPaidUseCaseImpl(processedPort, directory, sender);
    }

    @Test
    @DisplayName("flujo feliz: resuelve email, envía por canal EMAIL con prioridad HIGH y marca procesado")
    void happyPath() {
        var eventId = UUID.randomUUID();
        var useCase = useCase(id -> Optional.of(new RecipientContact("ada@empresa.com")));

        var result = useCase.process(command(eventId));

        assertThat(result).isEqualTo(ProcessOrderPaidUseCase.Result.PROCESSED);
        assertThat(processed).contains(eventId);
        var emailCommand = sendUseCase.commands().getFirst();
        assertThat(emailCommand.channel()).isEqualTo(new NotificationChannel.Email("ada@empresa.com"));
        assertThat(emailCommand.priority()).isEqualTo(NotificationPriority.HIGH);
        assertThat(emailCommand.recipient().value()).isEqualTo("ada@empresa.com");
    }

    @Test
    @DisplayName("además del email genera un push web NORMAL al userId (fase 5)")
    void ademasDelEmailGeneraPushWeb() {
        var cmd = command(UUID.randomUUID());
        var useCase = useCase(id -> Optional.of(new RecipientContact("ada@empresa.com")));

        useCase.process(cmd);

        assertThat(sendUseCase.commands())
                .extracting(c -> c.channel().channelType())
                .containsExactly("EMAIL", "WEB");
        var webCommand = sendUseCase.commands().get(1);
        assertThat(webCommand.channel())
                .isEqualTo(new NotificationChannel.Web(cmd.userId().toString()));
        assertThat(webCommand.priority()).isEqualTo(NotificationPriority.NORMAL);
        assertThat(webCommand.recipient().value()).isEqualTo(cmd.userId().toString());
        assertThat(webCommand.userId().id()).isEqualTo(cmd.userId());
        assertThat(webCommand.content().subject()).isEqualTo("Pedido confirmado");
        // la fixture es un pedido 100 % digital: sin envio que prometer
        // (variantes de texto cubiertas en OrderPaidWebComposerTest)
        assertThat(webCommand.content().body())
                .isEqualTo("Tu pedido " + cmd.orderId().toString().substring(0, 8)
                        + " está pagado. Ya puedes descargar tus productos.");
    }

    @Test
    @DisplayName("push web FAILED: best-effort, no bloquea ni repite el email — PROCESSED y marcado")
    void elPushWebFallidoNoBloqueaNiRepiteElEmail() {
        var cmd = command(UUID.randomUUID());
        sendUseCase.returnInOrder(new NotificationStatus.Sent(Instant.now()),
                new NotificationStatus.Failed("Redis caido"));
        var useCase = useCase(id -> Optional.of(new RecipientContact("ada@empresa.com")));

        var result = useCase.process(cmd);

        assertThat(result).isEqualTo(ProcessOrderPaidUseCase.Result.PROCESSED);
        assertThat(processed).contains(cmd.eventId());
        // un solo intento de email y un solo intento de web: nada se reintenta
        assertThat(sendUseCase.commands())
                .extracting(c -> c.channel().channelType())
                .containsExactly("EMAIL", "WEB");
    }

    @Test
    @DisplayName("push web que LANZA excepción: también best-effort — PROCESSED y marcado")
    void elPushWebQueLanzaTampocoBloquea() {
        var cmd = command(UUID.randomUUID());
        SendNotificationUseCase throwingOnWeb = c -> {
            if (c.channel() instanceof NotificationChannel.Web) {
                throw new IllegalStateException("persistencia caida");
            }
            return sendUseCase.send(c);
        };
        var useCase = useCase(id -> Optional.of(new RecipientContact("ada@empresa.com")), throwingOnWeb);

        var result = useCase.process(cmd);

        assertThat(result).isEqualTo(ProcessOrderPaidUseCase.Result.PROCESSED);
        assertThat(processed).contains(cmd.eventId());
        // el email salio una sola vez (el doble grabador solo vio el send de email)
        assertThat(sendUseCase.commands())
                .extracting(c -> c.channel().channelType())
                .containsExactly("EMAIL");
    }

    @Test
    @DisplayName("eventId ya procesado: no-op, no envía nada")
    void duplicateIsNoOp() {
        var eventId = UUID.randomUUID();
        processed.add(eventId);
        var useCase = useCase(id -> Optional.of(new RecipientContact("ada@empresa.com")));

        assertThat(useCase.process(command(eventId))).isEqualTo(ProcessOrderPaidUseCase.Result.DUPLICATE);
        assertThat(sendUseCase.commands()).isEmpty();
    }

    @Test
    @DisplayName("usuario inexistente: no-entregable definitivo, se marca procesado sin enviar")
    void unknownRecipientIsMarkedProcessed() {
        var eventId = UUID.randomUUID();
        var useCase = useCase(id -> Optional.empty());

        assertThat(useCase.process(command(eventId))).isEqualTo(ProcessOrderPaidUseCase.Result.RECIPIENT_UNKNOWN);
        assertThat(processed).contains(eventId);
        assertThat(sendUseCase.commands()).isEmpty();
    }

    @Test
    @DisplayName("canal email FAILED: lanza SIN marcar procesado y sin intentar el push web")
    void failedChannelThrowsWithoutMarking() {
        var eventId = UUID.randomUUID();
        sendUseCase.alwaysReturn(new NotificationStatus.Failed("SMTP caido"));
        var useCase = useCase(id -> Optional.of(new RecipientContact("ada@empresa.com")));

        assertThatThrownBy(() -> useCase.process(command(eventId)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("SMTP caido");
        assertThat(processed).doesNotContain(eventId);
        // el email critico fallo: no se llega al push web
        assertThat(sendUseCase.commands()).hasSize(1);
    }
}
