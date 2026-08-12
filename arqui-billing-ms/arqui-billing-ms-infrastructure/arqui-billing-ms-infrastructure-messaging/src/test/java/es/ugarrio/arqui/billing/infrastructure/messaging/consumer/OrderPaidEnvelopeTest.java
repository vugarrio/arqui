package es.ugarrio.arqui.billing.infrastructure.messaging.consumer;

import es.ugarrio.arqui.billing.domain.exception.InvalidInvoiceDataException;
import es.ugarrio.arqui.billing.domain.model.DiscountSnapshot;
import com.networknt.schema.JsonSchemaFactory;
import com.networknt.schema.SpecVersion;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Contrato consumidor↔productor: los samples que este consumer sabe parsear deben validar
 * contra los JSON Schema REALES de order-ms (arqui-order-ms/contracts/) — mismo patrón
 * que notification-ms fase 3. Si order-ms evoluciona el contrato, este test lo delata.
 */
class OrderPaidEnvelopeTest {

    private static final String ORDER_PAID_V1_SAMPLE = """
            {
              "eventId": "019f4a00-0000-7000-8000-000000000001",
              "eventType": "OrderPaid",
              "schemaVersion": 1,
              "occurredOn": "2026-07-12T10:30:00Z",
              "aggregateId": "019f3fc8-864f-70f7-9cb6-3dd521184bc6",
              "payload": {
                "orderId": "019f3fc8-864f-70f7-9cb6-3dd521184bc6",
                "userId": "bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb",
                "paidAt": "2026-07-12T10:30:00Z",
                "total": {"amount": 89.80, "currency": "EUR"},
                "taxTotal": {"amount": 15.58, "currency": "EUR"},
                "taxBreakdown": [
                  {"ratePct": 21, "base": {"amount": 74.22, "currency": "EUR"}, "tax": {"amount": 15.58, "currency": "EUR"}}
                ],
                "lines": [
                  {"productId": "019f3b47-d1cf-76bf-af1f-6f1708795d33", "sku": "KB-MECH-001",
                   "name": "Teclado mecánico", "type": "PHYSICAL", "quantity": 1,
                   "unitPrice": {"amount": 79.90, "currency": "EUR"}, "digitalAssetRef": null},
                  {"productId": "019f3b47-d1cf-76bf-af1f-6f1708795d34", "sku": "EB-KAFKA-01",
                   "name": "Ebook Kafka", "type": "DIGITAL", "quantity": 1,
                   "unitPrice": {"amount": 9.90, "currency": "EUR"},
                   "digitalAssetRef": "https://cdn.arqui.local/assets/ebook-kafka.pdf"}
                ]
              }
            }
            """;

    /** Sample v2 (fase 4): schemaVersion 2 + bloque discount; total y desglose ya NETOS. */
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
                   "unitPrice": {"amount": 79.90, "currency": "EUR"}, "digitalAssetRef": null},
                  {"productId": "019f3b47-d1cf-76bf-af1f-6f1708795d34", "sku": "EB-KAFKA-01",
                   "name": "Ebook Kafka", "type": "DIGITAL", "quantity": 1,
                   "unitPrice": {"amount": 9.90, "currency": "EUR"},
                   "digitalAssetRef": "https://cdn.arqui.local/assets/ebook-kafka.pdf"}
                ]
              }
            }
            """;

    @Test
    @DisplayName("el sample v1 valida contra el schema REAL de order-ms")
    void v1SampleValidatesAgainstProducerContract() throws Exception {
        assertThat(validate(ORDER_PAID_V1_SAMPLE, "order-paid.v1.schema.json")).isEmpty();
    }

    @Test
    @DisplayName("el sample v2 (con discount) valida contra el schema REAL de order-ms")
    void v2SampleValidatesAgainstProducerContract() throws Exception {
        assertThat(validate(ORDER_PAID_V2_SAMPLE, "order-paid.v2.schema.json")).isEmpty();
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
    @DisplayName("parsea v1 a IssueInvoiceCommand: ids, líneas con productId, IVA, sin discount")
    void parsesV1ToCommand() {
        var command = OrderPaidEnvelope.parse(ORDER_PAID_V1_SAMPLE).orElseThrow();

        assertThat(command.eventId().toString()).isEqualTo("019f4a00-0000-7000-8000-000000000001");
        assertThat(command.orderId().toString()).isEqualTo("019f3fc8-864f-70f7-9cb6-3dd521184bc6");
        assertThat(command.total().amount()).isEqualByComparingTo(new BigDecimal("89.80"));
        assertThat(command.total().currency()).isEqualTo("EUR");
        assertThat(command.lines()).hasSize(2);
        assertThat(command.lines().getFirst().productId().toString())
                .isEqualTo("019f3b47-d1cf-76bf-af1f-6f1708795d33");
        assertThat(command.lines().getFirst().unitPrice().amount()).isEqualByComparingTo(new BigDecimal("79.90"));
        assertThat(command.taxBreakdown()).hasSize(1);
        assertThat(command.taxBreakdown().getFirst().ratePct()).isEqualByComparingTo(new BigDecimal("21"));
        assertThat(command.discount()).isNull();
    }

    @Test
    @DisplayName("parsea el bloque discount de v2 completo (código, tipo, valor, importe)")
    void parsesV2Discount() {
        var command = OrderPaidEnvelope.parse(ORDER_PAID_V2_SAMPLE).orElseThrow();

        assertThat(command.discount()).isNotNull();
        assertThat(command.discount().code()).isEqualTo("VERANO10");
        assertThat(command.discount().type()).isEqualTo(DiscountSnapshot.Type.PERCENT);
        assertThat(command.discount().value()).isEqualByComparingTo(new BigDecimal("10"));
        assertThat(command.discount().amount().amount()).isEqualByComparingTo(new BigDecimal("8.98"));
        assertThat(command.total().amount()).isEqualByComparingTo(new BigDecimal("80.82"));
    }

    @Test
    @DisplayName("normaliza importes sin decimales (121 → 121.00) para el Money del dominio")
    void normalizesScaleForMoney() {
        var sample = ORDER_PAID_V1_SAMPLE.replace("\"amount\": 89.80", "\"amount\": 89");
        var command = OrderPaidEnvelope.parse(sample).orElseThrow();

        assertThat(command.total().amount()).isEqualByComparingTo(new BigDecimal("89"));
    }

    @Test
    @DisplayName("OrderExpired se ignora (empty): no se factura lo no cobrado, no es error")
    void otherEventTypesAreSkipped() {
        var expired = ORDER_PAID_V1_SAMPLE.replace("\"OrderPaid\"", "\"OrderExpired\"");
        assertThat(OrderPaidEnvelope.parse(expired)).isEmpty();
    }

    @Test
    @DisplayName("schemaVersion desconocida lanza UnsupportedEventException (→ DLQ)")
    void unknownVersionGoesToDlq() {
        var v99 = ORDER_PAID_V1_SAMPLE.replace("\"schemaVersion\": 1", "\"schemaVersion\": 99");
        assertThatThrownBy(() -> OrderPaidEnvelope.parse(v99))
                .isInstanceOf(OrderPaidEnvelope.UnsupportedEventException.class);
    }

    @Test
    @DisplayName("campo obligatorio ausente lanza IllegalArgumentException (→ DLQ)")
    void missingFieldGoesToDlq() {
        var sinUserId = ORDER_PAID_V1_SAMPLE.replace(
                "\"userId\": \"bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb\",", "");
        assertThatThrownBy(() -> OrderPaidEnvelope.parse(sinUserId))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("userId");
    }

    @Test
    @DisplayName("payload que viola la forma del dominio (cantidad 0) lanza InvalidInvoiceData (→ DLQ)")
    void invalidDomainShapeGoesToDlq() {
        var cantidadCero = ORDER_PAID_V1_SAMPLE.replace("\"quantity\": 1,", "\"quantity\": 0,");
        assertThatThrownBy(() -> OrderPaidEnvelope.parse(cantidadCero))
                .isInstanceOf(InvalidInvoiceDataException.class);
    }
}
