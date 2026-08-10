package com.arqui.order.infrastructure.persistence.stock.entity;

import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.Version;
import org.springframework.data.relational.core.mapping.Column;
import org.springframework.data.relational.core.mapping.MappedCollection;
import org.springframework.data.relational.core.mapping.Table;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

/**
 * Raíz del agregado StockItem (identidad = productId de la réplica). on_hand nunca negativo
 * (I-7); disponible se calcula en el dominio (nunca columna). @Version es la red para
 * caminos que no pasan por el lock pesimista (decisión 5). Reservas = colección anidada.
 *
 * Las reservas se mapean como Set (no List): no tienen orden de negocio y cada una lleva su
 * propia PK (stock_reservation.id). Un List obligaría a una columna key en stock_reservation
 * que no existe ni tendría sentido; el Set solo necesita el idColumn = product_id.
 */
@Table("stock_item")
public record StockItemEntity(
        @Id UUID productId,
        @Column("on_hand") int onHand,
        @Version long version,
        @Column("updated_at") Instant updatedAt,
        @MappedCollection(idColumn = "product_id") Set<StockReservationEntity> reservations) {
}
