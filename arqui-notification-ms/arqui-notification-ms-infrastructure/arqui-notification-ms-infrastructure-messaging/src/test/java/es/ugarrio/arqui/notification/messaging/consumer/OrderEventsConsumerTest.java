package es.ugarrio.arqui.notification.messaging.consumer;

import es.ugarrio.arqui.notification.usecase.ProcessOrderPaidCommand;
import es.ugarrio.arqui.notification.usecase.ProcessOrderPaidUseCase;
import es.ugarrio.arqui.notification.usecase.ProcessOrderStatusCommand;
import es.ugarrio.arqui.notification.usecase.ProcessOrderStatusUseCase;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

/**
 * Glue del routing por eventType (fase 5): cada evento del topic acaba en SU caso de uso
 * y solo en el suyo; los tipos que no nos incumben se ackean sin procesar. El detalle del
 * parseo lo cubren OrderPaidEnvelopeTest/OrderStatusEnvelopeTest — aqui solo el enrutado.
 *
 * Dobles a mano (estilo del micro, sin Mockito): stubs que registran las invocaciones.
 */
class OrderEventsConsumerTest {

    /** Sample OrderPaid v2 (fase 4, con discount) — mismo shape que OrderPaidEnvelopeTest. */
    private static final String ORDER_PAID_V2_SAMPLE = """
            {
              "eventId": "019f4a00-0000-7000-8000-000000000002",
              "eventType": "OrderPaid",
              "schemaVersion": 2,
              "occurredOn": "2026-07-12T10:30:00Z",
              "aggregateId": "019f3fc8-864f-70f7-9cb6-3dd521184bc7",
              "payload": {
                "orderId": "019f3fc8-864f-70f7-9cb6-3dd521184bc7",
                "userId": "bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb",
                "paidAt": "2026-07-12T10:30:00Z",
                "total": {"amount": 80.82, "currency": "EUR"},
                "taxTotal": {"amount": 14.02, "currency": "EUR"},
                "taxBreakdown": [
                  {"ratePct": 21, "base": {"amount": 66.80, "currency": "EUR"}, "tax": {"amount": 14.02, "currency": "EUR"}}
                ],
                "discount": {"code": "VERANO10", "type": "PERCENT", "value": 10,
                             "amount": {"amount": 8.98, "currency": "EUR"}},
                "lines": [
                  {"productId": "019f3b47-d1cf-76bf-af1f-6f1708795d33", "sku": "KB-MECH-001",
                   "name": "Teclado mecánico", "type": "PHYSICAL", "quantity": 1,
                   "unitPrice": {"amount": 79.90, "currency": "EUR"}, "digitalAssetRef": null}
                ]
              }
            }
            """;

    /** Sample OrderShipped v1 — mismo shape que OrderStatusEnvelopeTest. */
    private static final String ORDER_SHIPPED_SAMPLE = """
            {
              "eventId": "11111111-1111-1111-1111-111111111111",
              "eventType": "OrderShipped",
              "schemaVersion": 1,
              "occurredOn": "2026-07-16T10:00:00Z",
              "aggregateId": "22222222-2222-2222-2222-222222222222",
              "payload": {
                "orderId": "22222222-2222-2222-2222-222222222222",
                "userId": "33333333-3333-3333-3333-333333333333",
                "shippedAt": "2026-07-16T10:00:00Z"
              }
            }
            """;

    /** Sample OrderDelivered v1 — mismo shape que OrderStatusEnvelopeTest. */
    private static final String ORDER_DELIVERED_SAMPLE = """
            {
              "eventId": "44444444-4444-4444-4444-444444444444",
              "eventType": "OrderDelivered",
              "schemaVersion": 1,
              "occurredOn": "2026-07-17T18:30:00Z",
              "aggregateId": "22222222-2222-2222-2222-222222222222",
              "payload": {
                "orderId": "22222222-2222-2222-2222-222222222222",
                "userId": "33333333-3333-3333-3333-333333333333",
                "deliveredAt": "2026-07-17T18:30:00Z"
              }
            }
            """;

    private final RecordingPaidUseCase paidUseCase = new RecordingPaidUseCase();
    private final RecordingStatusUseCase statusUseCase = new RecordingStatusUseCase();
    private final OrderEventsConsumer consumer = new OrderEventsConsumer(paidUseCase, statusUseCase);

    @Test
    @DisplayName("OrderPaid v2 → SOLO el use case de Paid")
    void orderPaidVaSoloAlUseCaseDePaid() {
        consumer.onOrderEvent(ORDER_PAID_V2_SAMPLE);

        assertThat(paidUseCase.received).hasSize(1);
        assertThat(paidUseCase.received.getFirst().orderId().toString())
                .isEqualTo("019f3fc8-864f-70f7-9cb6-3dd521184bc7");
        assertThat(statusUseCase.received).isEmpty();
    }

    @Test
    @DisplayName("OrderShipped v1 → SOLO el use case de Status con milestone SHIPPED")
    void orderShippedVaSoloAlUseCaseDeStatus() {
        consumer.onOrderEvent(ORDER_SHIPPED_SAMPLE);

        assertThat(statusUseCase.received).hasSize(1);
        assertThat(statusUseCase.received.getFirst().milestone())
                .isEqualTo(ProcessOrderStatusCommand.Milestone.SHIPPED);
        assertThat(paidUseCase.received).isEmpty();
    }

    @Test
    @DisplayName("OrderDelivered v1 → SOLO el use case de Status con milestone DELIVERED")
    void orderDeliveredVaSoloAlUseCaseDeStatus() {
        consumer.onOrderEvent(ORDER_DELIVERED_SAMPLE);

        assertThat(statusUseCase.received).hasSize(1);
        assertThat(statusUseCase.received.getFirst().milestone())
                .isEqualTo(ProcessOrderStatusCommand.Milestone.DELIVERED);
        assertThat(paidUseCase.received).isEmpty();
    }

    @Test
    @DisplayName("eventType desconocido (OrderExpired) no invoca ninguno y no lanza (ack)")
    void eventTypeDesconocidoSeIgnoraSinLanzar() {
        var expired = ORDER_SHIPPED_SAMPLE.replace("\"OrderShipped\"", "\"OrderExpired\"");

        assertThatCode(() -> consumer.onOrderEvent(expired)).doesNotThrowAnyException();

        assertThat(paidUseCase.received).isEmpty();
        assertThat(statusUseCase.received).isEmpty();
    }

    private static final class RecordingPaidUseCase implements ProcessOrderPaidUseCase {
        final List<ProcessOrderPaidCommand> received = new ArrayList<>();

        @Override
        public Result process(ProcessOrderPaidCommand command) {
            received.add(command);
            return Result.PROCESSED;
        }
    }

    private static final class RecordingStatusUseCase implements ProcessOrderStatusUseCase {
        final List<ProcessOrderStatusCommand> received = new ArrayList<>();

        @Override
        public Result process(ProcessOrderStatusCommand command) {
            received.add(command);
            return Result.PROCESSED;
        }
    }
}
