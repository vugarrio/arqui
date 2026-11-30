package es.ugarrio.arqui.notification.usecase;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class OrderStatusWebComposerTest {

    private static ProcessOrderStatusCommand cmd(ProcessOrderStatusCommand.Milestone milestone) {
        return new ProcessOrderStatusCommand(UUID.randomUUID(),
                UUID.fromString("019f3fc8-864f-70f7-9cb6-3dd521184bc6"),
                UUID.randomUUID(), Instant.parse("2026-07-16T10:30:00Z"), milestone);
    }

    @Test
    @DisplayName("SHIPPED: subject 'Pedido enviado' y body con el prefijo corto del pedido")
    void componeTextoDeShipped() {
        var command = cmd(ProcessOrderStatusCommand.Milestone.SHIPPED);

        var content = OrderStatusWebComposer.compose(command);

        assertThat(content.subject()).isEqualTo("Pedido enviado");
        assertThat(content.body())
                .isEqualTo("Tu pedido " + command.orderId().toString().substring(0, 8)
                        + " está en camino.");
    }

    @Test
    @DisplayName("DELIVERED: subject 'Pedido entregado' y body con el prefijo corto del pedido")
    void componeTextoDeDelivered() {
        var command = cmd(ProcessOrderStatusCommand.Milestone.DELIVERED);

        var content = OrderStatusWebComposer.compose(command);

        assertThat(content.subject()).isEqualTo("Pedido entregado");
        assertThat(content.body())
                .isEqualTo("Tu pedido " + command.orderId().toString().substring(0, 8)
                        + " ha sido entregado. ¡Gracias por tu compra!");
    }
}
