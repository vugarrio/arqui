package es.ugarrio.arqui.order.bootstrap.it;

import es.ugarrio.arqui.order.application.checkout.command.CheckoutCommand;
import es.ugarrio.arqui.order.application.order.command.PaymentOutcomeCommand;
import es.ugarrio.arqui.order.application.port.in.checkout.CheckoutUseCase;
import es.ugarrio.arqui.order.application.port.in.order.HandlePaymentOutcomeUseCase;
import es.ugarrio.arqui.order.bootstrap.it.support.TestDataSeeder;
import es.ugarrio.arqui.order.domain.order.Order;
import io.opentelemetry.api.OpenTelemetry;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.context.Scope;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.Duration;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/**
 * IT del patrón Outbox (I-10, decisión 2 del diseño): la transición del pedido a PAID y la
 * fila de outbox se escriben en la MISMA transacción; el relay (poller @Scheduled real,
 * activo en el contexto bootstrap) la publica a Kafka y marca published_at. Postgres + Kafka reales.
 */
class OutboxSameCommitIT extends AbstractIntegrationTest {

    @Autowired
    private CheckoutUseCase checkoutUseCase;
    @Autowired
    private HandlePaymentOutcomeUseCase handlePaymentOutcome;
    @Autowired
    private TestDataSeeder seeder;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private OpenTelemetry openTelemetry;

    private static CheckoutCommand.ShippingAddressData address() {
        return new CheckoutCommand.ShippingAddressData("Ana", "Calle 1", null, "28013",
                "Madrid", "Madrid", "ES", "600123456");
    }

    private Order aPendingPhysicalOrder(UUID userId) {
        var product = seeder.seedPhysicalProduct("SKU-OB-" + userId, "50.00");
        seeder.seedStock(product, 10);
        seeder.seedCart(userId, product, 1);
        return checkoutUseCase.execute(new CheckoutCommand(userId, "idem-ob-" + userId, address()));
    }

    @Test
    @DisplayName("al pagar, la fila OrderPaid queda en outbox en el mismo commit que la transición a PAID")
    void orderPaidWrittenToOutboxInSameCommit() {
        var userId = UUID.randomUUID();
        var order = aPendingPhysicalOrder(userId);

        handlePaymentOutcome.execute(new PaymentOutcomeCommand(
                order.id(), PaymentOutcomeCommand.PaymentOutcome.AUTHORIZED));

        // El pedido quedó PAID y la fila de outbox existe: consistencia inmediata (I-10).
        String status = jdbc.queryForObject("SELECT status FROM orders WHERE id = ?", String.class, order.id().value());
        assertThat(status).isEqualTo("PAID");

        Integer outboxRows = jdbc.queryForObject(
                "SELECT count(*) FROM outbox WHERE aggregate_id = ? AND event_type = 'OrderPaid'",
                Integer.class, order.id().value());
        assertThat(outboxRows).isEqualTo(1);
    }

    @Test
    @DisplayName("el traceparent de la petición viaja en la fila: es lo único que sobrevive al salto de hilo")
    void traceparentIsPersistedWithTheEvent() {
        var userId = UUID.randomUUID();
        var order = aPendingPhysicalOrder(userId);

        // Simula el span de la petición HTTP: en un IT no hay servidor, así que el contexto
        // que el publisher debe capturar hay que abrirlo a mano.
        Span span = openTelemetry.getTracer("it").spanBuilder("POST /api/orders").startSpan();
        try (Scope ignored = span.makeCurrent()) {
            handlePaymentOutcome.execute(new PaymentOutcomeCommand(
                    order.id(), PaymentOutcomeCommand.PaymentOutcome.AUTHORIZED));
        } finally {
            span.end();
        }

        String traceparent = jdbc.queryForObject(
                "SELECT traceparent FROM outbox WHERE aggregate_id = ? AND event_type = 'OrderPaid'",
                String.class, order.id().value());

        // El traceId del span que atendió la petición, no el del relay que publicará después.
        assertThat(traceparent)
                .isNotNull()
                .contains(span.getSpanContext().getTraceId());
    }

    @Test
    @DisplayName("sin span activo el evento se guarda con traceparent NULL y el relay lo publica igual")
    void eventWithoutTraceContextIsStillPublished() {
        var userId = UUID.randomUUID();
        var order = aPendingPhysicalOrder(userId);

        handlePaymentOutcome.execute(new PaymentOutcomeCommand(
                order.id(), PaymentOutcomeCommand.PaymentOutcome.AUTHORIZED));

        String traceparent = jdbc.queryForObject(
                "SELECT traceparent FROM outbox WHERE aggregate_id = ? AND event_type = 'OrderPaid'",
                String.class, order.id().value());
        assertThat(traceparent).isNull();

        // Lo que importa: la observabilidad no puede condicionar la publicación del evento.
        await().atMost(Duration.ofSeconds(20)).pollInterval(Duration.ofMillis(500)).untilAsserted(() -> {
            Integer published = jdbc.queryForObject(
                    "SELECT count(*) FROM outbox WHERE aggregate_id = ? AND published_at IS NOT NULL",
                    Integer.class, order.id().value());
            assertThat(published).isEqualTo(1);
        });
    }

    @Test
    @DisplayName("el relay publica la fila pendiente a Kafka y la marca published_at")
    void relayPublishesAndMarksPublished() {
        var userId = UUID.randomUUID();
        var order = aPendingPhysicalOrder(userId);
        handlePaymentOutcome.execute(new PaymentOutcomeCommand(
                order.id(), PaymentOutcomeCommand.PaymentOutcome.AUTHORIZED));

        // El relay @Scheduled corre cada ~1s en el contexto real: esperamos a que marque published_at.
        await().atMost(Duration.ofSeconds(20)).pollInterval(Duration.ofMillis(500)).untilAsserted(() -> {
            Integer published = jdbc.queryForObject(
                    "SELECT count(*) FROM outbox WHERE aggregate_id = ? AND published_at IS NOT NULL",
                    Integer.class, order.id().value());
            assertThat(published).isEqualTo(1);
        });
    }
}
