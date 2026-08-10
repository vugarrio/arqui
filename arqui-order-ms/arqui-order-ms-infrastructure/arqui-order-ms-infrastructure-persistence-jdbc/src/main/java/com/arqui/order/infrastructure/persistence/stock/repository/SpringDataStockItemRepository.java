package com.arqui.order.infrastructure.persistence.stock.repository;

import com.arqui.order.infrastructure.persistence.stock.entity.StockItemEntity;
import org.springframework.data.repository.CrudRepository;

import java.util.UUID;

/**
 * Repositorio interno del agregado StockItem. El CRUD (incluida la carga de reservas
 * anidadas por {@code @MappedCollection}) lo da Spring Data JDBC.
 *
 * El lock pesimista (decisión 5, I-7) NO se hace aquí: un {@code @Query} propio no
 * poblaría la colección anidada de reservas. El adapter {@code JdbcStockItemRepository}
 * adquiere el lock con un {@code SELECT ... FOR UPDATE} sobre stock_item (solo bloquea la
 * fila raíz) y luego carga el agregado COMPLETO con findById — reservas incluidas.
 */
public interface SpringDataStockItemRepository extends CrudRepository<StockItemEntity, UUID> {
}
