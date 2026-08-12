package es.ugarrio.arqui.notification.messaging.consumer;

import es.ugarrio.arqui.notification.usecase.ProcessOrderStatusCommand;
import com.networknt.schema.JsonSchemaFactory;
import com.networknt.schema.SpecVersion;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Contrato consumidor↔productor (fase 5): los samples que este consumer sabe parsear deben
 * validar contra los JSON Schema REALES de order-ms (arqui-order-ms/contracts/
 * order-shipped.v1 y order-delivered.v1) — mismo patrón que OrderPaidEnvelopeTest.
 */
class OrderStatusEnvelopeTest {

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

    @Test
    @DisplayName("el sample OrderShipped valida contra el schema v1 REAL de order-ms")
    void shippedSampleValidatesAgainstProducerContract() throws Exception {
        assertThat(validate(ORDER_SHIPPED_SAMPLE, "order-shipped.v1.schema.json")).isEmpty();
    }

    @Test
    @DisplayName("el sample OrderDelivered valida contra el schema v1 REAL de order-ms")
    void deliveredSampleValidatesAgainstProducerContract() throws Exception {
        assertThat(validate(ORDER_DELIVERED_SAMPLE, "order-delivered.v1.schema.json")).isEmpty();
    }

    private static java.util.Set<com.networknt.schema.ValidationMessage> validate(
            String sample, String schemaFile) throws Exception {
        var schemaPath = Path.of("../../../arqui-order-ms/contracts/" + schemaFile)
                .toAbsolutePath().normalize();
        assertThat(schemaPath).exists();
        var schema = JsonSchemaFactory.getInstance(SpecVersion.VersionFlag.V202012)
                .getSchema(Files.readString(schemaPath));
        return schema.validate(sample, com.networknt.schema.InputFormat.JSON);
    }

    @Test
    @DisplayName("parsea OrderShipped v1: ids, milestone SHIPPED y occurredOn = shippedAt")
    void parseaOrderShippedV1() {
        var command = OrderStatusEnvelope.parse(ORDER_SHIPPED_SAMPLE).orElseThrow();

        assertThat(command.milestone()).isEqualTo(ProcessOrderStatusCommand.Milestone.SHIPPED);
        assertThat(command.eventId().toString()).isEqualTo("11111111-1111-1111-1111-111111111111");
        assertThat(command.orderId().toString()).isEqualTo("22222222-2222-2222-2222-222222222222");
        assertThat(command.userId().toString()).isEqualTo("33333333-3333-3333-3333-333333333333");
        assertThat(command.occurredOn()).isEqualTo(Instant.parse("2026-07-16T10:00:00Z"));
    }

    @Test
    @DisplayName("parsea OrderDelivered v1: milestone DELIVERED y occurredOn = deliveredAt")
    void parseaOrderDeliveredV1() {
        var command = OrderStatusEnvelope.parse(ORDER_DELIVERED_SAMPLE).orElseThrow();

        assertThat(command.milestone()).isEqualTo(ProcessOrderStatusCommand.Milestone.DELIVERED);
        assertThat(command.orderId().toString()).isEqualTo("22222222-2222-2222-2222-222222222222");
        assertThat(command.userId().toString()).isEqualTo("33333333-3333-3333-3333-333333333333");
        assertThat(command.occurredOn()).isEqualTo(Instant.parse("2026-07-17T18:30:00Z"));
    }

    @Test
    @DisplayName("otros tipos del topic (OrderPaid…) se ignoran (empty), no es un error")
    void ignoraOtrosTipos() {
        assertThat(OrderStatusEnvelope.parse("{\"eventType\":\"OrderPaid\",\"schemaVersion\":2}")).isEmpty();
    }

    @Test
    @DisplayName("schemaVersion desconocida lanza UnsupportedEventException (→ DLQ)")
    void versionDesconocidaVaADlq() {
        var raw = "{\"eventType\":\"OrderShipped\",\"schemaVersion\":99}";
        assertThatThrownBy(() -> OrderStatusEnvelope.parse(raw))
                .isInstanceOf(OrderStatusEnvelope.UnsupportedEventException.class);

        var deliveredV99 = ORDER_DELIVERED_SAMPLE.replace("\"schemaVersion\": 1", "\"schemaVersion\": 99");
        assertThatThrownBy(() -> OrderStatusEnvelope.parse(deliveredV99))
                .isInstanceOf(OrderStatusEnvelope.UnsupportedEventException.class);
    }

    @Test
    @DisplayName("payload sin campo obligatorio lanza IllegalArgumentException (→ DLQ)")
    void payloadSinCampoObligatorioLanza() {
        var sinUserId = ORDER_SHIPPED_SAMPLE.replace(
                "\"userId\": \"33333333-3333-3333-3333-333333333333\",", "");
        assertThatThrownBy(() -> OrderStatusEnvelope.parse(sinUserId))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("userId");
    }
}
