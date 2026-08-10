package com.arqui.order.infrastructure.persistence.stock.entity;

import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Column;
import org.springframework.data.relational.core.mapping.Table;

import java.time.Instant;
import java.util.UUID;

/**
 * Reserva de stock dentro del agregado StockItem (colección anidada). Tiene id propio
 * (identidad del dominio) pero pertenece al agregado: se guarda/borra con la raíz.
 * status = ACTIVE|CONFIRMED|RELEASED; expires_at solo relevante en ACTIVE.
 */
@Table("stock_reservation")
public record StockReservationEntity(
        @Id UUID id,
        @Column("order_id") UUID orderId,
        int quantity,
        String status,
        @Column("expires_at") Instant expiresAt,
        @Column("resolved_at") Instant resolvedAt) {
}
