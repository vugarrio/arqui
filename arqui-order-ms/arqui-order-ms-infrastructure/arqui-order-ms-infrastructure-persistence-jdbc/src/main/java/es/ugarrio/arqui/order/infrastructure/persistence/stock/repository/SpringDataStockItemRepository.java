package es.ugarrio.arqui.order.infrastructure.persistence.stock.repository;

import es.ugarrio.arqui.order.infrastructure.persistence.stock.entity.StockItemEntity;
import org.springframework.data.repository.CrudRepository;

import java.util.UUID;

/**
 * Repositorio interno de la RAÍZ del agregado StockItem (fila stock_item, plana desde D-5).
 * El CRUD de la raíz lo da Spring Data JDBC; las reservas ya no viajan aquí — el adapter
 * {@code JdbcStockItemRepository} las lee/escribe con SQL directo sobre stock_reservation.
 *
 * El lock pesimista (decisión 5, I-7) NO se hace aquí: el adapter adquiere el lock con un
 * {@code SELECT ... FOR UPDATE} sobre stock_item (solo bloquea la fila raíz) y luego carga
 * la raíz con findById + las reservas con su propia consulta.
 */
public interface SpringDataStockItemRepository extends CrudRepository<StockItemEntity, UUID> {
}
