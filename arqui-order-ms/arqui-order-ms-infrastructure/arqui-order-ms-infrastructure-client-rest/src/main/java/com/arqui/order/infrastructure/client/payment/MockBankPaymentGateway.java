package com.arqui.order.infrastructure.client.payment;

import com.arqui.order.application.port.out.payment.BankPaymentGateway;
import com.arqui.order.domain.payment.PaymentIntent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.client.RestClient;

/**
 * ACL hacia el banco (mock de fase 2): el vocabulario del banco muere aquí (A-10). Simula
 * la autorización y dispara el callback ASÍNCRONO — como haría un PSP real — hacia
 * /api/payments/bank-callback, firmando el body con HMAC-SHA256 (el secreto compartido).
 *
 * La referencia de cobro que viaja al banco ES la clave de idempotencia del intento
 * (diseño §4.4): el callback siempre correlaciona, aunque el proceso muera entre submit y
 * commit. En este mock el desenlace es AUTHORIZED por defecto; un importe terminado en .13
 * simula un rechazo recuperable — gancho de prueba sin tocar el resto del flujo.
 */
@Component
public class MockBankPaymentGateway implements BankPaymentGateway {

    private static final Logger log = LoggerFactory.getLogger(MockBankPaymentGateway.class);

    private final RestClient restClient;
    private final HmacSigner hmacSigner;
    private final String callbackUrl;
    private final long callbackDelayMs;

    public MockBankPaymentGateway(RestClient.Builder restClientBuilder,
                           @Value("${order.bank.hmac-secret}") String hmacSecret,
                           @Value("${order.bank.callback-url:http://localhost:8084/api/payments/bank-callback}") String callbackUrl,
                           @Value("${order.bank.callback-delay-ms:300}") long callbackDelayMs) {
        this.restClient = restClientBuilder.build();
        this.hmacSigner = new HmacSigner(hmacSecret);
        this.callbackUrl = callbackUrl;
        this.callbackDelayMs = callbackDelayMs;
    }

    @Override
    public String submitCharge(PaymentIntent intent) {
        String bankReference = "BANK-" + intent.idempotencyKey();
        log.info("Banco mock: cobro aceptado para intent {} (ref {})", intent.id().value(), bankReference);
        // El desenlace se decide ya, pero el callback se envía asíncrono (como un PSP real).
        boolean recoverableRejection = isRejectionTrigger(intent);
        String chargeReference = intent.idempotencyKey();
        // Un PSP real llama de vuelta DESPUÉS de que confirmemos el cobro: el callback tiene que
        // ver el intento ya COMMITEADO. submitCharge se invoca dentro de la tx de StartPayment,
        // así que diferimos el disparo a after-commit — si no, hay carrera callback-vs-commit y
        // el callback busca un intento que aún no es visible (404). Mismo principio que el
        // borrado diferido del carrito (design §4.2). Sin tx activa (tests), se envía directo.
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    scheduleCallback(chargeReference, recoverableRejection);
                }
            });
        } else {
            scheduleCallback(chargeReference, recoverableRejection);
        }
        return bankReference;
    }

    @Override
    public void requestRefund(PaymentIntent intent) {
        // Mock: la devolución es inmediata y sin callback (el dominio marca REFUNDED acto seguido).
        log.info("Banco mock: devolución solicitada para intent {} (ref {})",
                intent.id().value(), intent.idempotencyKey());
    }

    /** Dispara el callback firmado tras un pequeño retardo (hilo aparte: no bloquea el submit). */
    @Async
    public void scheduleCallback(String chargeReference, boolean recoverableRejection) {
        try {
            Thread.sleep(callbackDelayMs);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return;
        }
        String body = recoverableRejection
                ? rejectedBody(chargeReference)
                : authorizedBody(chargeReference);
        String signature = hmacSigner.sign(body);
        try {
            restClient.post()
                    .uri(callbackUrl)
                    .header("X-Signature", signature)
                    .header("Content-Type", "application/json")
                    .body(body)
                    .retrieve()
                    .toBodilessEntity();
        } catch (RuntimeException e) {
            // El callback puede reintentarse; el intento en vuelo lo abandonará el timer si nunca llega.
            log.warn("Callback del banco falló para {}: {}", chargeReference, e.getMessage());
        }
    }

    private static boolean isRejectionTrigger(PaymentIntent intent) {
        var scaled = intent.amount().amount().movePointRight(2).longValueExact() % 100;
        return scaled == 13L; // importe terminado en .13 → rechazo recuperable (gancho de prueba)
    }

    private static String authorizedBody(String chargeReference) {
        return "{\"chargeReference\":\"" + chargeReference + "\",\"outcome\":\"AUTHORIZED\"}";
    }

    private static String rejectedBody(String chargeReference) {
        return "{\"chargeReference\":\"" + chargeReference + "\",\"outcome\":\"REJECTED\","
                + "\"failureCode\":\"INSUFFICIENT_FUNDS\",\"recoverable\":true}";
    }
}
