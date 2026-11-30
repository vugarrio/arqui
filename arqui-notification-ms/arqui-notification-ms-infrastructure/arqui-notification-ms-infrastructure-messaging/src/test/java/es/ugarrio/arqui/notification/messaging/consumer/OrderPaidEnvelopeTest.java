package es.ugarrio.arqui.notification.messaging.consumer;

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
 * Contrato consumidor↔productor: el sample que este consumer sabe parsear debe validar
 * contra el JSON Schema REAL de order-ms (arqui-order-ms/contracts/) — mismo patron que
 * el contract test de order-ms contra product-ms.
 */
class OrderPaidEnvelopeTest {

    private static final String ORDER_PAID_SAMPLE = """
            {
              "eventId": "019f4a00-0000-7000-8000-000000000001",
              "eventType": "OrderPaid",
              "schemaVersion": 1,
              "occurredOn": "2026-07-08T10:30:00Z",
              "aggregateId": "019f3fc8-864f-70f7-9cb6-3dd521184bc6",
              "payload": {
                "orderId": "019f3fc8-864f-70f7-9cb6-3dd521184bc6",
                "userId": "bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb",
                "paidAt": "2026-07-08T10:30:00Z",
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
    @DisplayName("el sample del consumer valida contra el schema v1 REAL de order-ms")
    void sampleValidatesAgainstProducerContract() throws Exception {
        assertThat(validate(ORDER_PAID_SAMPLE, "order-paid.v1.schema.json")).isEmpty();
    }

    @Test
    @DisplayName("el sample v2 (con discount) valida contra el schema v2 REAL de order-ms")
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
    @DisplayName("parsea OrderPaid completo: ids, importes, IVA y digitalAssetRef")
    void parsesOrderPaid() {
        var command = OrderPaidEnvelope.parse(ORDER_PAID_SAMPLE).orElseThrow();

        assertThat(command.orderId().toString()).isEqualTo("019f3fc8-864f-70f7-9cb6-3dd521184bc6");
        assertThat(command.total().amount()).isEqualByComparingTo(new BigDecimal("89.80"));
        assertThat(command.taxBreakdown()).hasSize(1);
        assertThat(command.taxBreakdown().getFirst().ratePct()).isEqualByComparingTo(new BigDecimal("21"));
        assertThat(command.lines()).hasSize(2);
        assertThat(command.lines().getFirst().digitalAssetRef()).isNull();
        assertThat(command.lines().getLast().isDigital()).isTrue();
        assertThat(command.lines().getLast().digitalAssetRef()).endsWith("ebook-kafka.pdf");
    }

    @Test
    @DisplayName("parsea OrderPaid v2: discount con código e importe; sin cupón, discount null")
    void parsesV2Discount() {
        var withCoupon = OrderPaidEnvelope.parse(ORDER_PAID_V2_SAMPLE).orElseThrow();
        var withoutCoupon = OrderPaidEnvelope.parse(ORDER_PAID_SAMPLE).orElseThrow();

        assertThat(withCoupon.discount()).isNotNull();
        assertThat(withCoupon.discount().code()).isEqualTo("VERANO10");
        assertThat(withCoupon.discount().amount().amount()).isEqualByComparingTo(new BigDecimal("8.98"));
        assertThat(withCoupon.total().amount()).isEqualByComparingTo(new BigDecimal("80.82"));
        assertThat(withoutCoupon.discount()).isNull();
    }

    @Test
    @DisplayName("OrderExpired se ignora (empty), no es un error")
    void otherEventTypesAreSkipped() {
        var expired = ORDER_PAID_SAMPLE.replace("\"OrderPaid\"", "\"OrderExpired\"");
        assertThat(OrderPaidEnvelope.parse(expired)).isEmpty();
    }

    @Test
    @DisplayName("schemaVersion desconocida lanza UnsupportedEventException (→ DLQ)")
    void unknownVersionGoesToDlq() {
        var v99 = ORDER_PAID_SAMPLE.replace("\"schemaVersion\": 1", "\"schemaVersion\": 99");
        assertThatThrownBy(() -> OrderPaidEnvelope.parse(v99))
                .isInstanceOf(OrderPaidEnvelope.UnsupportedEventException.class);
    }
}
