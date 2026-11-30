package es.ugarrio.arqui.order.infrastructure.persistence.payment.entity;

import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.Version;
import org.springframework.data.relational.core.mapping.Column;
import org.springframework.data.relational.core.mapping.Table;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Raíz del agregado PaymentIntent (tablas pay_*; SOLO las toca el módulo payment, I-18).
 * El estado sealed se desnormaliza a token + campos derivados (bank_reference,
 * failure_code, failure_recoverable, submitted_at, resolved_at). order_id es referencia
 * lógica SIN FK (la frontera del módulo se trata como si fuera otro servicio, análisis §6†).
 *
 * Los asientos de auditoría NO son colección anidada: se insertan aparte con cada save
 * (append incremental), como el libro de movimientos de stock.
 *
 * @Version es obligatorio: el @Id es UUIDv7 asignado a mano por el dominio; sin @Version
 * Spring Data JDBC no distingue INSERT de UPDATE y siempre haría UPDATE (0 filas) — la raíz
 * nunca se insertaría y el asiento de auditoría violaría la FK. version=0 ⇒ INSERT.
 */
@Table("pay_payment_intent")
public record PaymentIntentEntity(
        @Id UUID id,
        @Version long version,
        @Column("order_id") UUID orderId,
        @Column("attempt_no") int attemptNo,
        BigDecimal amount,
        String currency,
        String status,
        @Column("idempotency_key") String idempotencyKey,
        @Column("bank_reference") String bankReference,
        @Column("failure_code") String failureCode,
        @Column("failure_recoverable") Boolean failureRecoverable,
        @Column("created_at") Instant createdAt,
        @Column("submitted_at") Instant submittedAt,
        @Column("resolved_at") Instant resolvedAt) {
}
