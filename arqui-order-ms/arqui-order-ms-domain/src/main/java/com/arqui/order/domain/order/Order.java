package com.arqui.order.domain.order;

import com.arqui.order.domain.exception.InvalidOrderDataException;
import com.arqui.order.domain.exception.InvalidOrderStateException;
import com.arqui.order.domain.order.event.OrderEvent;
import com.arqui.order.domain.order.event.OrderExpired;
import com.arqui.order.domain.order.event.OrderPaid;
import com.arqui.order.domain.shared.Money;
import com.arqui.order.domain.shared.OrderId;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Aggregate root del pedido. Las líneas viven DENTRO de la frontera (snapshot, I-2);
 * los totales y el desglose de IVA se calculan al construir y son inmutables (I-3).
 * Clase mutable con factorías estáticas: el root tiene ciclo de vida real y un record
 * inmutable complicaría la reconstitución desde persistencia (mismo criterio que Product
 * en product-ms).
 *
 * El pedido NO conoce la máquina de estados del pago (I-18): solo recibe sus desenlaces
 * a través de {@code HandlePaymentOutcomeUseCase} (markPaid / markPaymentFailed).
 */
public class Order {

    private final OrderId id;
    private final UUID userId;
    private final List<OrderLine> lines;
    private final ShippingAddress shippingAddress; // null si 100 % digital (I-9)
    private final String idempotencyKey;           // I-14
    private final Instant createdAt;
    private final Money total;
    private final Money taxTotal;
    private final TaxBreakdown taxBreakdown;
    private OrderStatus status;

    /**
     * Token de concurrencia opaco (optimistic locking, @Version). NO es lógica de negocio:
     * el dominio solo lo transporta a lo largo del hexágono para que el save del adapter use
     * la versión que se leyó al cargar el agregado, no una releída de BD. 0 en creación.
     */
    private long version;

    private final List<OrderEvent> domainEvents = new ArrayList<>();

    private Order(OrderId id, UUID userId, List<OrderLine> lines, ShippingAddress shippingAddress,
                  String idempotencyKey, Instant createdAt, OrderStatus status, long version) {
        this.id = id;
        this.userId = userId;
        this.lines = List.copyOf(lines);
        this.shippingAddress = shippingAddress;
        this.idempotencyKey = idempotencyKey;
        this.createdAt = createdAt;
        this.status = status;
        this.version = version;
        // I-3: derivado de las líneas, nunca almacenado a mano
        var currency = lines.getFirst().unitPrice().currency();
        this.total = lines.stream().map(OrderLine::lineTotal).reduce(Money.zero(currency), Money::plus);
        this.taxBreakdown = TaxBreakdown.fromLines(lines);
        this.taxTotal = taxBreakdown.totalTax(currency);
    }

    /**
     * La transacción central del checkout (UC-05). Nace directamente en PENDING_PAYMENT:
     * CREATED es un paso efímero intra-transacción (ver {@link OrderStatus}).
     * Las reservas de stock nacen en la MISMA transacción de application (I-6) —
     * el agregado no toca stock: son fronteras transaccionales distintas coordinadas
     * por el caso de uso.
     */
    public static Order checkout(OrderId id, UUID userId, List<OrderLine> lines,
                                 ShippingAddress shippingAddress, String idempotencyKey,
                                 Instant now, Duration paymentWindow) {
        if (userId == null) {
            throw new InvalidOrderDataException("El pedido requiere userId");
        }
        if (lines == null || lines.isEmpty()) {
            throw new InvalidOrderDataException("Un pedido tiene al menos una línea (I-1)");
        }
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new InvalidOrderDataException("El checkout requiere clave de idempotencia (I-14)");
        }
        if (now == null || paymentWindow == null || paymentWindow.isNegative() || paymentWindow.isZero()) {
            throw new InvalidOrderDataException("La ventana de pago debe ser positiva");
        }
        boolean hasPhysical = lines.stream().anyMatch(OrderLine::isPhysical);
        if (hasPhysical && shippingAddress == null) {
            throw new InvalidOrderDataException("Un pedido con líneas físicas exige dirección de envío (I-9)");
        }
        if (!hasPhysical && shippingAddress != null) {
            throw new InvalidOrderDataException("Un pedido 100 % digital no lleva dirección de envío (I-9)");
        }
        return new Order(id, userId, lines, shippingAddress, idempotencyKey, now,
                new OrderStatus.PendingPayment(now.plus(paymentWindow)), 0L);
    }

    /**
     * Reconstitución desde persistencia (adapter JDBC). No re-valida transiciones.
     * {@code version} es el token de concurrencia leído de BD (@Version).
     */
    public static Order reconstitute(OrderId id, UUID userId, List<OrderLine> lines,
                                     ShippingAddress shippingAddress, String idempotencyKey,
                                     Instant createdAt, OrderStatus status, long version) {
        return new Order(id, userId, lines, shippingAddress, idempotencyKey, createdAt, status, version);
    }

    /**
     * Desenlace "pago autorizado" (UC-07, I-10): PENDING_PAYMENT → PAID, y si el pedido es
     * 100 % digital → DELIVERED directo (A-7). Emite OrderPaid — la confirmación de la
     * reserva y la outbox van en la misma transacción de application.
     * No re-juzga el reloj: la ventana de pago la aplica el timer (dos relojes en
     * desacuerdo son peores que una carrera que ya cubre I-13).
     */
    public void markPaid(Instant now) {
        if (!(status instanceof OrderStatus.PendingPayment)) {
            throw new InvalidOrderStateException("PAID", status.label());
        }
        this.status = new OrderStatus.Paid(now);
        domainEvents.add(buildOrderPaid(now));
        if (isFullyDigital()) {
            this.status = new OrderStatus.Delivered(now);
        }
    }

    /** Desenlace "rechazo definitivo" (UC-07 flujo 2b): la reserva la libera el caso de uso. */
    public void markPaymentFailed(Instant now) {
        if (!(status instanceof OrderStatus.PendingPayment)) {
            throw new InvalidOrderStateException("PAYMENT_FAILED", status.label());
        }
        this.status = new OrderStatus.PaymentFailed(now);
    }

    /** UC-08: solo expira lo vencido y no pagado. Emite OrderExpired. */
    public void expire(Instant now) {
        if (!(status instanceof OrderStatus.PendingPayment pending)) {
            throw new InvalidOrderStateException("EXPIRED", status.label());
        }
        if (now.isBefore(pending.expiresAt())) {
            throw new InvalidOrderStateException("EXPIRED", "PENDING_PAYMENT aún no vencido");
        }
        this.status = new OrderStatus.Expired(now);
        domainEvents.add(buildOrderExpired(now));
    }

    /** Transición de admin (aplazada a fase 3, trivial: se deja modelada). */
    public void markShipped(Instant now) {
        if (!(status instanceof OrderStatus.Paid)) {
            throw new InvalidOrderStateException("SHIPPED", status.label());
        }
        this.status = new OrderStatus.Shipped(now);
    }

    /** Transición de admin (aplazada a fase 3). Solo para pedidos con líneas físicas. */
    public void markDelivered(Instant now) {
        if (!(status instanceof OrderStatus.Shipped)) {
            throw new InvalidOrderStateException("DELIVERED", status.label());
        }
        this.status = new OrderStatus.Delivered(now);
    }

    /** ¿Admite pago? (StartPayment y desenlaces del banco preguntan esto, no el estado.) */
    public boolean isChargeable() {
        return status instanceof OrderStatus.PendingPayment;
    }

    public boolean isFullyDigital() {
        return lines.stream().noneMatch(OrderLine::isPhysical);
    }

    public List<OrderLine> physicalLines() {
        return lines.stream().filter(OrderLine::isPhysical).toList();
    }

    /** Vencimiento de la ventana de pago; null si el pedido ya salió de PENDING_PAYMENT. */
    public Instant expiresAt() {
        return status instanceof OrderStatus.PendingPayment p ? p.expiresAt() : null;
    }

    public List<OrderEvent> pullDomainEvents() {
        var events = List.copyOf(domainEvents);
        domainEvents.clear();
        return events;
    }

    private OrderPaid buildOrderPaid(Instant paidAt) {
        var eventLines = lines.stream()
                .map(l -> new OrderPaid.Line(l.productId(), l.sku(), l.name(), l.type(),
                        l.quantity(), l.unitPrice(), l.digitalAssetRef()))
                .toList();
        return new OrderPaid(id, userId, paidAt, total, taxTotal, taxBreakdown, eventLines);
    }

    private OrderExpired buildOrderExpired(Instant expiredAt) {
        var eventLines = lines.stream()
                .map(l -> new OrderExpired.Line(l.productId(), l.sku(), l.name(), l.quantity()))
                .toList();
        return new OrderExpired(id, userId, expiredAt, total, eventLines);
    }

    public OrderId id() {
        return id;
    }

    public UUID userId() {
        return userId;
    }

    public List<OrderLine> lines() {
        return lines;
    }

    public ShippingAddress shippingAddress() {
        return shippingAddress;
    }

    public String idempotencyKey() {
        return idempotencyKey;
    }

    public Instant createdAt() {
        return createdAt;
    }

    public Money total() {
        return total;
    }

    public Money taxTotal() {
        return taxTotal;
    }

    public TaxBreakdown taxBreakdown() {
        return taxBreakdown;
    }

    public OrderStatus status() {
        return status;
    }

    /** Token de concurrencia (@Version). Opaco: no participa en ninguna regla de negocio. */
    public long version() {
        return version;
    }

    /**
     * Sincroniza el token de concurrencia con el valor que devolvió la persistencia tras un
     * save. Lo llama SOLO el adapter JDBC, nunca el dominio ni la application: permite que un
     * agregado guardado dos veces en la misma transacción (p. ej. StartPayment: create→submit)
     * haga UPDATE en el segundo save con la versión que dejó el primero. No es lógica de negocio.
     */
    public void applyPersistedVersion(long persistedVersion) {
        this.version = persistedVersion;
    }

    public boolean hasPhysicalLines() {
        return !isFullyDigital();
    }
}
