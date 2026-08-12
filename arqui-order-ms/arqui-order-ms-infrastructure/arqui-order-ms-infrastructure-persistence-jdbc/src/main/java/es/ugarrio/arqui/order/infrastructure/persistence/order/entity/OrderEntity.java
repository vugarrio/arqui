package es.ugarrio.arqui.order.infrastructure.persistence.order.entity;

import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.Version;
import org.springframework.data.relational.core.mapping.Column;
import org.springframework.data.relational.core.mapping.MappedCollection;
import org.springframework.data.relational.core.mapping.Table;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Raíz del agregado Order en persistencia (Spring Data JDBC, orientada al agregado: sin
 * proxies ni lazy-loading). Las líneas son colección anidada; la dirección va embebida
 * (snapshot 1:1, análisis §6) — nullable en pedido 100 % digital (I-9). El estado se
 * desnormaliza a token + timestamps (expires_at/paid_at/expired_at/cancelled_at) para
 * que el índice parcial de expiración sea barato.
 */
@Table("orders")
public record OrderEntity(
        @Id UUID id,
        @Column("user_id") UUID userId,
        String status,
        @Column("total_amount") BigDecimal totalAmount,
        String currency,
        @Column("tax_total_amount") BigDecimal taxTotalAmount,
        // Snapshot del cupón (I-23, fase 4); todo null si el pedido no llevó cupón
        @Column("discount_code") String discountCode,
        @Column("discount_type") String discountType,
        @Column("discount_value") BigDecimal discountValue,
        @Column("discount_amount") BigDecimal discountAmount,
        @Column("idempotency_key") String idempotencyKey,
        @Column("expires_at") Instant expiresAt,
        @Column("created_at") Instant createdAt,
        @Column("paid_at") Instant paidAt,
        @Column("shipped_at") Instant shippedAt,
        @Column("delivered_at") Instant deliveredAt,
        @Column("expired_at") Instant expiredAt,
        @Column("failed_at") Instant failedAt,
        @Column("cancelled_at") Instant cancelledAt,
        @Column("cancelled_reason") String cancelledReason,
        // Dirección embebida (snapshot inmutable); todo null si 100 % digital
        @Column("ship_recipient") String shipRecipient,
        @Column("ship_street") String shipStreet,
        @Column("ship_line2") String shipLine2,
        @Column("ship_postal_code") String shipPostalCode,
        @Column("ship_city") String shipCity,
        @Column("ship_province") String shipProvince,
        @Column("ship_country") String shipCountry,
        @Column("ship_phone") String shipPhone,
        @Version long version,
        @MappedCollection(idColumn = "order_id", keyColumn = "seq") List<OrderLineEntity> lines) {
}
