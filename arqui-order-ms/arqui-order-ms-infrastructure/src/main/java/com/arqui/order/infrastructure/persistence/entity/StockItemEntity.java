package com.arqui.order.infrastructure.persistence.entity;

import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.Version;
import org.springframework.data.relational.core.mapping.Column;
import org.springframework.data.relational.core.mapping.MappedCollection;
import org.springframework.data.relational.core.mapping.Table;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Raíz del agregado StockItem (identidad = productId de la réplica). on_hand nunca negativo
 * (I-7); disponible se calcula en el dominio (nunca columna). @Version es la red para
 * caminos que no pasan por el lock pesimista (decisión 5). Reservas = colección anidada.
 */
@Table("stock_item")
public record StockItemEntity(
        @Id UUID productId,
        @Column("on_hand") int onHand,
        @Version long version,
        @Column("updated_at") Instant updatedAt,
        @MappedCollection(idColumn = "product_id") List<StockReservationEntity> reservations) {
}
