package es.ugarrio.arqui.notification.usecase;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class OrderPaidWebComposerTest {

    private static ProcessOrderPaidCommand cmd(List<ProcessOrderPaidCommand.Line> lines) {
        var eur = new ProcessOrderPaidCommand.Amount(new BigDecimal("9.90"), "EUR");
        return new ProcessOrderPaidCommand(UUID.randomUUID(),
                UUID.fromString("019f3fc8-864f-70f7-9cb6-3dd521184bc6"),
                UUID.randomUUID(), Instant.parse("2026-07-16T10:30:00Z"), eur, eur,
                List.of(new ProcessOrderPaidCommand.TaxLine(BigDecimal.TEN, eur, eur)), lines);
    }

    private static ProcessOrderPaidCommand.Line digital() {
        return new ProcessOrderPaidCommand.Line("EB-1", "Ebook Kafka", "DIGITAL", 1,
                new ProcessOrderPaidCommand.Amount(new BigDecimal("9.90"), "EUR"), "asset-ref");
    }

    private static ProcessOrderPaidCommand.Line physical() {
        return new ProcessOrderPaidCommand.Line("KB-1", "Teclado", "PHYSICAL", 1,
                new ProcessOrderPaidCommand.Amount(new BigDecimal("79.90"), "EUR"), null);
    }

    @Test
    @DisplayName("pedido 100 % digital: no promete envío — invita a descargar")
    void componePedidoTodoDigital() {
        var command = cmd(List.of(digital()));

        var content = OrderPaidWebComposer.compose(command);

        assertThat(content.subject()).isEqualTo("Pedido confirmado");
        assertThat(content.body())
                .isEqualTo("Tu pedido " + command.orderId().toString().substring(0, 8)
                        + " está pagado. Ya puedes descargar tus productos.");
    }

    @Test
    @DisplayName("pedido con alguna línea física: anuncia el envío futuro")
    void componePedidoConLineaFisica() {
        var command = cmd(List.of(physical(), digital()));

        var content = OrderPaidWebComposer.compose(command);

        assertThat(content.subject()).isEqualTo("Pedido confirmado");
        assertThat(content.body())
                .isEqualTo("Tu pedido " + command.orderId().toString().substring(0, 8)
                        + " está pagado. Te avisaremos cuando salga.");
    }
}
