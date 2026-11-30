package es.ugarrio.arqui.order.infrastructure.persistence.stock.entity;

import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.Version;
import org.springframework.data.relational.core.mapping.Column;
import org.springframework.data.relational.core.mapping.Table;

import java.time.Instant;
import java.util.UUID;

/**
 * Raíz del agregado StockItem (identidad = productId de la réplica). on_hand nunca negativo
 * (I-7); disponible se calcula en el dominio (nunca columna). @Version es la red para
 * caminos que no pasan por el lock pesimista (decisión 5).
 *
 * Raíz PLANA (cierra D-5): las reservas ya NO son {@code @MappedCollection} — un save()
 * sobre un agregado con colección anidada hace DELETE + INSERT de TODOS los hijos en Spring
 * Data JDBC, no un INSERT incremental, y el checkout llama a save() una vez por línea física
 * dentro del lock pesimista. {@code JdbcStockItemRepository} persiste stock_reservation con
 * INSERT/UPDATE directos, solo para las reservas que el dominio marcó como modificadas.
 */
@Table("stock_item")
public record StockItemEntity(
        @Id UUID productId,
        @Column("on_hand") int onHand,
        @Version long version,
        @Column("updated_at") Instant updatedAt) {
}
