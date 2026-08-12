package es.ugarrio.arqui.order.domain.payment;

import es.ugarrio.arqui.order.domain.exception.InvalidOrderDataException;
import es.ugarrio.arqui.order.domain.exception.InvalidPaymentStateException;
import es.ugarrio.arqui.order.domain.fixture.PaymentFixture;
import es.ugarrio.arqui.order.domain.shared.OrderId;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static es.ugarrio.arqui.order.domain.fixture.PaymentFixture.NOW;
import static es.ugarrio.arqui.order.domain.fixture.PaymentFixture.eur;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Máquina de estados del PaymentIntent (flujo 2c): CREATED → SUBMITTED → AUTHORIZED|REJECTED|
 * ABANDONED; AUTHORIZED → REFUNDED; ABANDONED → AUTHORIZED (callback tardío, I-13).
 * Idempotencia de clave (I-12) y auditoría acumulada.
 */
class PaymentIntentTest {

    @Nested
    @DisplayName("Creación (I-12)")
    class Create {

        @Test
        @DisplayName("un intento nace en CREATED, en curso, con un asiento CREATED")
        void createsInCreatedState() {
            var intent = PaymentFixture.createdIntent();

            assertThat(intent.status()).isInstanceOf(PaymentIntentStatus.Created.class);
            assertThat(intent.isInFlight()).isTrue();
            assertThat(intent.isTerminallyResolved()).isFalse();
            assertThat(intent.pullAuditEntries())
                    .singleElement()
                    .extracting(PaymentAuditEntry::type)
                    .isEqualTo(PaymentAuditType.CREATED);
        }

        @Test
        @DisplayName("I-12: la clave de idempotencia es obligatoria")
        void idempotencyKeyRequired() {
            assertThatThrownBy(() -> PaymentIntent.create(PaymentIntentId.newId(), OrderId.newId(),
                    1, eur("10.00"), "  ", NOW))
                    .isInstanceOf(InvalidOrderDataException.class)
                    .hasMessageContaining("idempotencia");
        }

        @Test
        @DisplayName("el importe del cobro debe ser positivo (cero se rechaza)")
        void zeroAmountRejected() {
            assertThatThrownBy(() -> PaymentIntent.create(PaymentIntentId.newId(), OrderId.newId(),
                    1, eur("0.00"), "key", NOW))
                    .isInstanceOf(InvalidOrderDataException.class)
                    .hasMessageContaining("mayor que cero");
        }

        @Test
        @DisplayName("el número de intento empieza en 1 (0 se rechaza)")
        void attemptNoStartsAtOne() {
            assertThatThrownBy(() -> PaymentIntent.create(PaymentIntentId.newId(), OrderId.newId(),
                    0, eur("10.00"), "key", NOW))
                    .isInstanceOf(InvalidOrderDataException.class);
        }
    }

    @Nested
    @DisplayName("submit — envío al banco vía ACL")
    class Submit {

        @Test
        @DisplayName("CREATED → SUBMITTED con referencia bancaria y asiento")
        void submitFromCreated() {
            var intent = PaymentFixture.createdIntent();
            intent.pullAuditEntries();
            intent.submit("bank-ref-9", NOW.plusSeconds(1));

            assertThat(intent.status()).isInstanceOf(PaymentIntentStatus.Submitted.class);
            assertThat(intent.isInFlight()).isTrue();
            assertThat(intent.pullAuditEntries())
                    .singleElement()
                    .extracting(PaymentAuditEntry::type)
                    .isEqualTo(PaymentAuditType.SUBMITTED);
        }

        @Test
        @DisplayName("no se puede reenviar un intento ya SUBMITTED")
        void doubleSubmitRejected() {
            var intent = PaymentFixture.submittedIntent();
            assertThatThrownBy(() -> intent.submit("otra-ref", NOW.plusSeconds(2)))
                    .isInstanceOf(InvalidPaymentStateException.class);
        }
    }

    @Nested
    @DisplayName("authorize — pago autorizado (A-5)")
    class Authorize {

        @Test
        @DisplayName("SUBMITTED → AUTHORIZED, terminalmente resuelto")
        void authorizeFromSubmitted() {
            var intent = PaymentFixture.submittedIntent();
            intent.authorize(NOW.plusSeconds(5));

            assertThat(intent.status()).isInstanceOf(PaymentIntentStatus.Authorized.class);
            assertThat(intent.isInFlight()).isFalse();
            assertThat(intent.isTerminallyResolved()).isTrue();
        }

        @Test
        @DisplayName("I-13: callback tardío — ABANDONED → AUTHORIZED es válido (permite refund automático)")
        void authorizeFromAbandoned() {
            var intent = PaymentFixture.submittedIntent();
            intent.abandon(NOW.plusSeconds(900));
            intent.pullAuditEntries();

            intent.authorize(NOW.plusSeconds(905));
            assertThat(intent.status()).isInstanceOf(PaymentIntentStatus.Authorized.class);
        }

        @Test
        @DisplayName("no se puede autorizar un intento en CREATED (aún no salió al banco)")
        void cannotAuthorizeCreated() {
            var intent = PaymentFixture.createdIntent();
            assertThatThrownBy(() -> intent.authorize(NOW.plusSeconds(5)))
                    .isInstanceOf(InvalidPaymentStateException.class);
        }
    }

    @Nested
    @DisplayName("reject — rechazo del banco (A-10)")
    class Reject {

        @Test
        @DisplayName("SUBMITTED → REJECTED recuperable (el pedido puede reintentar, UC-12)")
        void rejectRecoverable() {
            var intent = PaymentFixture.submittedIntent();
            intent.reject("INSUFFICIENT_FUNDS", true, NOW.plusSeconds(5));

            assertThat(intent.status()).isInstanceOf(PaymentIntentStatus.Rejected.class);
            var rejected = (PaymentIntentStatus.Rejected) intent.status();
            assertThat(rejected.recoverable()).isTrue();
            assertThat(intent.isTerminallyResolved()).isTrue();
        }

        @Test
        @DisplayName("SUBMITTED → REJECTED definitivo")
        void rejectDefinitive() {
            var intent = PaymentFixture.submittedIntent();
            intent.reject("FRAUD", false, NOW.plusSeconds(5));
            assertThat(((PaymentIntentStatus.Rejected) intent.status()).recoverable()).isFalse();
        }

        @Test
        @DisplayName("el rechazo exige código de fallo (A-10)")
        void rejectRequiresFailureCode() {
            var intent = PaymentFixture.submittedIntent();
            assertThatThrownBy(() -> intent.reject("  ", true, NOW.plusSeconds(5)))
                    .isInstanceOf(InvalidOrderDataException.class);
        }

        @Test
        @DisplayName("no se puede rechazar un intento no enviado")
        void cannotRejectCreated() {
            var intent = PaymentFixture.createdIntent();
            assertThatThrownBy(() -> intent.reject("X", true, NOW))
                    .isInstanceOf(InvalidPaymentStateException.class);
        }
    }

    @Nested
    @DisplayName("abandon — ventana vencida (UC-08 paso 4)")
    class Abandon {

        @Test
        @DisplayName("SUBMITTED → ABANDONED; no cuenta como resuelto (el callback tardío aún se procesa)")
        void abandonFromSubmitted() {
            var intent = PaymentFixture.submittedIntent();
            intent.abandon(NOW.plusSeconds(900));

            assertThat(intent.status()).isInstanceOf(PaymentIntentStatus.Abandoned.class);
            assertThat(intent.isInFlight()).isFalse();
            assertThat(intent.isTerminallyResolved()).isFalse();
        }

        @Test
        @DisplayName("CREATED → ABANDONED también es válido (nunca llegó a enviarse)")
        void abandonFromCreated() {
            var intent = PaymentFixture.createdIntent();
            intent.abandon(NOW.plusSeconds(900));
            assertThat(intent.status()).isInstanceOf(PaymentIntentStatus.Abandoned.class);
        }

        @Test
        @DisplayName("no se puede abandonar un intento ya autorizado")
        void cannotAbandonAuthorized() {
            var intent = PaymentFixture.submittedIntent();
            intent.authorize(NOW.plusSeconds(5));
            assertThatThrownBy(() -> intent.abandon(NOW.plusSeconds(900)))
                    .isInstanceOf(InvalidPaymentStateException.class);
        }
    }

    @Nested
    @DisplayName("refund — devolución (I-13)")
    class Refund {

        @Test
        @DisplayName("AUTHORIZED → REFUNDED con asientos REFUND_REQUESTED + REFUNDED")
        void refundFromAuthorized() {
            var intent = PaymentFixture.submittedIntent();
            intent.authorize(NOW.plusSeconds(5));
            intent.pullAuditEntries();

            intent.refund(NOW.plusSeconds(10));

            assertThat(intent.status()).isInstanceOf(PaymentIntentStatus.Refunded.class);
            assertThat(intent.pullAuditEntries())
                    .extracting(PaymentAuditEntry::type)
                    .containsExactly(PaymentAuditType.REFUND_REQUESTED, PaymentAuditType.REFUNDED);
        }

        @Test
        @DisplayName("I-13: callback tardío completo — ABANDONED → AUTHORIZED → REFUNDED (el dinero vuelve)")
        void lateCallbackFullRefundPath() {
            var intent = PaymentFixture.submittedIntent();
            intent.abandon(NOW.plusSeconds(900));
            intent.authorize(NOW.plusSeconds(905));
            intent.refund(NOW.plusSeconds(906));

            assertThat(intent.status()).isInstanceOf(PaymentIntentStatus.Refunded.class);
            assertThat(intent.isTerminallyResolved()).isTrue();
        }

        @Test
        @DisplayName("no se puede devolver un intento no autorizado")
        void cannotRefundSubmitted() {
            var intent = PaymentFixture.submittedIntent();
            assertThatThrownBy(() -> intent.refund(NOW.plusSeconds(5)))
                    .isInstanceOf(InvalidPaymentStateException.class);
        }
    }

    @Nested
    @DisplayName("recordCallback y auditoría acumulada")
    class Audit {

        @Test
        @DisplayName("recordCallback registra el payload crudo sin cambiar de estado")
        void recordCallbackAudits() {
            var intent = PaymentFixture.submittedIntent();
            intent.recordCallback("{\"status\":\"AUTHORIZED\"}", NOW.plusSeconds(5));

            assertThat(intent.status()).isInstanceOf(PaymentIntentStatus.Submitted.class);
            var entry = intent.pullAuditEntries().getFirst();
            assertThat(entry.type()).isEqualTo(PaymentAuditType.CALLBACK_RECEIVED);
            assertThat(entry.rawPayload()).contains("AUTHORIZED");
        }

        @Test
        @DisplayName("pullAuditEntries vacía la cola tras leerla")
        void pullDrainsAudit() {
            var intent = PaymentFixture.createdIntent();
            assertThat(intent.pullAuditEntries()).isNotEmpty();
            assertThat(intent.pullAuditEntries()).isEmpty();
        }

        @Test
        @DisplayName("la auditoría acumula todas las transiciones en orden")
        void auditAccumulatesInOrder() {
            var intent = PaymentFixture.createdIntent();
            intent.submit("ref", NOW.plusSeconds(1));
            intent.recordCallback("{}", NOW.plusSeconds(2));
            intent.authorize(NOW.plusSeconds(3));

            assertThat(intent.pullAuditEntries())
                    .extracting(PaymentAuditEntry::type)
                    .containsExactly(PaymentAuditType.CREATED, PaymentAuditType.SUBMITTED,
                            PaymentAuditType.CALLBACK_RECEIVED, PaymentAuditType.AUTHORIZED);
        }
    }
}
