package es.ugarrio.arqui.order.domain.payment;

import es.ugarrio.arqui.order.domain.exception.InvalidOrderDataException;
import es.ugarrio.arqui.order.domain.exception.InvalidPaymentStateException;
import es.ugarrio.arqui.order.domain.payment.PaymentIntentStatus.Abandoned;
import es.ugarrio.arqui.order.domain.payment.PaymentIntentStatus.Authorized;
import es.ugarrio.arqui.order.domain.payment.PaymentIntentStatus.Created;
import es.ugarrio.arqui.order.domain.payment.PaymentIntentStatus.Submitted;
import es.ugarrio.arqui.order.domain.shared.Money;
import es.ugarrio.arqui.order.domain.shared.OrderId;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Aggregate root del módulo payment (frontera interna, I-18): del pedido solo conoce su
 * {@link OrderId} y el importe — nunca líneas ni stock. Nadie fuera del módulo toca las
 * tablas pay_* ni este modelo; los desenlaces cruzan la frontera por interfaz
 * (HandlePaymentOutcomeUseCase).
 *
 * I-12: clave de idempotencia única e irrepetible por intento; un intento resuelto jamás
 * se reutiliza — el reintento es un intento NUEVO. La clave viaja al banco como referencia
 * de cobro, de modo que el callback siempre es correlacionable aunque el proceso muera
 * entre el submit y el commit (diseño §4.4).
 *
 * Toda transición acumula un {@link PaymentAuditEntry} que el adapter persiste con el save.
 */
public class PaymentIntent {

    private final PaymentIntentId id;
    private final OrderId orderId;
    private final int attemptNo;
    private final Money amount;
    private final String idempotencyKey;
    private final Instant createdAt;
    private PaymentIntentStatus status;

    /**
     * Token de concurrencia opaco (@Version). No es lógica de negocio: el agregado solo lo
     * transporta. Crítico aquí porque StartPayment guarda el MISMO intent dos veces por
     * transacción (create→submit) sin reasignarlo: tras el primer save (INSERT) su versión
     * debe quedar en 1 para que el segundo save sea UPDATE. 0 al crear.
     */
    private long version;

    private final List<PaymentAuditEntry> pendingAuditEntries = new ArrayList<>();

    private PaymentIntent(PaymentIntentId id, OrderId orderId, int attemptNo, Money amount,
                          String idempotencyKey, Instant createdAt, PaymentIntentStatus status,
                          long version) {
        if (id == null || orderId == null) {
            throw new InvalidOrderDataException("El intento de pago requiere id y pedido");
        }
        if (attemptNo < 1) {
            throw new InvalidOrderDataException("El número de intento empieza en 1: " + attemptNo);
        }
        if (amount == null || !amount.isPositive()) {
            throw new InvalidOrderDataException("El importe del cobro debe ser mayor que cero");
        }
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new InvalidOrderDataException("El intento exige clave de idempotencia (I-12)");
        }
        this.id = id;
        this.orderId = orderId;
        this.attemptNo = attemptNo;
        this.amount = amount;
        this.idempotencyKey = idempotencyKey;
        this.createdAt = createdAt;
        this.status = status;
        this.version = version;
    }

    public static PaymentIntent create(PaymentIntentId id, OrderId orderId, int attemptNo,
                                       Money amount, String idempotencyKey, Instant now) {
        var intent = new PaymentIntent(id, orderId, attemptNo, amount, idempotencyKey, now,
                new Created(), 0L);
        intent.pendingAuditEntries.add(new PaymentAuditEntry(PaymentAuditType.CREATED, null, now));
        return intent;
    }

    public static PaymentIntent reconstitute(PaymentIntentId id, OrderId orderId, int attemptNo,
                                             Money amount, String idempotencyKey, Instant createdAt,
                                             PaymentIntentStatus status, long version) {
        return new PaymentIntent(id, orderId, attemptNo, amount, idempotencyKey, createdAt, status,
                version);
    }

    /** El cobro salió hacia el banco (vía ACL). */
    public void submit(String bankReference, Instant now) {
        if (!(status instanceof Created)) {
            throw new InvalidPaymentStateException("SUBMITTED", status.label());
        }
        this.status = new Submitted(now, bankReference);
        pendingAuditEntries.add(new PaymentAuditEntry(PaymentAuditType.SUBMITTED, null, now));
    }

    /** I-13: el callback crudo se registra SIEMPRE, antes de decidir nada. */
    public void recordCallback(String rawPayload, Instant now) {
        pendingAuditEntries.add(new PaymentAuditEntry(PaymentAuditType.CALLBACK_RECEIVED, rawPayload, now));
    }

    /**
     * Autorizado (= cobrado, A-5). También desde ABANDONED: callback tardío — el caso de
     * uso ordenará la devolución automática acto seguido (el pedido nunca resucita, I-13).
     */
    public void authorize(Instant now) {
        if (!(status instanceof Submitted || status instanceof Abandoned)) {
            throw new InvalidPaymentStateException("AUTHORIZED", status.label());
        }
        this.status = new Authorized(now);
        pendingAuditEntries.add(new PaymentAuditEntry(PaymentAuditType.AUTHORIZED, null, now));
    }

    public void reject(String failureCode, boolean recoverable, Instant now) {
        if (!(status instanceof Submitted)) {
            throw new InvalidPaymentStateException("REJECTED", status.label());
        }
        this.status = new PaymentIntentStatus.Rejected(now, failureCode, recoverable);
        pendingAuditEntries.add(new PaymentAuditEntry(PaymentAuditType.REJECTED, null, now));
    }

    /** UC-08 paso 4: ventana vencida con cobro en vuelo y sin respuesta. */
    public void abandon(Instant now) {
        if (!(status instanceof Created || status instanceof Submitted)) {
            throw new InvalidPaymentStateException("ABANDONED", status.label());
        }
        this.status = new Abandoned(now);
        pendingAuditEntries.add(new PaymentAuditEntry(PaymentAuditType.ABANDONED, null, now));
    }

    /** Devolución (mock: inmediata — REFUND_REQUESTED y REFUNDED en el mismo instante). */
    public void refund(Instant now) {
        if (!(status instanceof Authorized)) {
            throw new InvalidPaymentStateException("REFUNDED", status.label());
        }
        this.status = new PaymentIntentStatus.Refunded(now);
        pendingAuditEntries.add(new PaymentAuditEntry(PaymentAuditType.REFUND_REQUESTED, null, now));
        pendingAuditEntries.add(new PaymentAuditEntry(PaymentAuditType.REFUNDED, null, now));
    }

    /** I-12: máximo un intento EN CURSO por pedido. */
    public boolean isInFlight() {
        return status instanceof Created || status instanceof Submitted;
    }

    /**
     * ¿Desenlace con efecto ya aplicado? (AUTHORIZED/REJECTED/REFUNDED). ABANDONED no
     * cuenta: un callback tardío sobre un intento abandonado aún debe procesarse (refund).
     */
    public boolean isTerminallyResolved() {
        return status instanceof Authorized
                || status instanceof PaymentIntentStatus.Rejected
                || status instanceof PaymentIntentStatus.Refunded;
    }

    public List<PaymentAuditEntry> pullAuditEntries() {
        var entries = List.copyOf(pendingAuditEntries);
        pendingAuditEntries.clear();
        return entries;
    }

    public PaymentIntentId id() {
        return id;
    }

    public OrderId orderId() {
        return orderId;
    }

    public int attemptNo() {
        return attemptNo;
    }

    public Money amount() {
        return amount;
    }

    public String idempotencyKey() {
        return idempotencyKey;
    }

    public Instant createdAt() {
        return createdAt;
    }

    public PaymentIntentStatus status() {
        return status;
    }

    /** Token de concurrencia (@Version). Opaco: no participa en ninguna regla de negocio. */
    public long version() {
        return version;
    }

    /**
     * Sincroniza el token de concurrencia con el valor devuelto por la persistencia tras save.
     * Lo llama SOLO el adapter JDBC. Imprescindible para el doble save de StartPayment
     * (create INSERT → submit UPDATE) sobre el mismo objeto. No es lógica de negocio.
     */
    public void applyPersistedVersion(long persistedVersion) {
        this.version = persistedVersion;
    }
}
