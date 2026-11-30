package es.ugarrio.arqui.order.domain.fixture;

import es.ugarrio.arqui.order.domain.payment.PaymentIntent;
import es.ugarrio.arqui.order.domain.payment.PaymentIntentId;
import es.ugarrio.arqui.order.domain.shared.Money;
import es.ugarrio.arqui.order.domain.shared.OrderId;

import java.math.BigDecimal;
import java.time.Instant;

/** Fixtures del módulo payment. */
public final class PaymentFixture {

    public static final Instant NOW = Instant.parse("2026-07-08T10:00:00Z");

    private PaymentFixture() {
    }

    public static Money eur(String amount) {
        return Money.of(new BigDecimal(amount), "EUR");
    }

    /** Intento recién creado (CREATED, attemptNo 1). */
    public static PaymentIntent createdIntent() {
        return PaymentIntent.create(PaymentIntentId.newId(), OrderId.newId(), 1,
                eur("99.98"), "pay-idem-1", NOW);
    }

    /** Intento ya enviado al banco (SUBMITTED), a la espera de callback. */
    public static PaymentIntent submittedIntent() {
        var intent = createdIntent();
        intent.submit("bank-ref-1", NOW.plusSeconds(1));
        intent.pullAuditEntries();
        return intent;
    }
}
