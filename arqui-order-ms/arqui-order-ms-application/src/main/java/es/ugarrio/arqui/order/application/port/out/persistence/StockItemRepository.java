package es.ugarrio.arqui.order.application.port.out.persistence;

import es.ugarrio.arqui.order.domain.stock.StockItem;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Adapter: JdbcStockItemRepository. save persiste la raíz (fila stock_item) y las reservas
 * modificadas desde la última carga (D-5: {@code StockItem#pullReservationChanges()}, nunca
 * el agregado completo); los movimientos van aparte ({@link StockMovementRepository}) — el
 * caso de uso los extrae con pullMovements().
 */
public interface StockItemRepository {

    StockItem save(StockItem item);

    Optional<StockItem> findById(UUID productId);

    /**
     * Decisión 5 del diseño (I-7 bajo campaña): SELECT … FOR UPDATE sobre stock_item —
     * lock pesimista por producto. CONTRATO DEL ADAPTER: adquirir los locks en orden
     * ascendente de productId (los ids llegan ya ordenados) para que dos checkouts con
     * productos cruzados no se interbloqueen.
     */
    List<StockItem> findByIdsLocking(Collection<UUID> productIds);

    /** Variante de un solo producto (confirmar/liberar reserva, entrada de stock). */
    Optional<StockItem> findByIdLocking(UUID productId);

    /**
     * Lectura batch SIN lock (consulta del backoffice, fase 4): el lock pesimista
     * (findByIdsLocking) queda para las escrituras del checkout. Ids sin ficha se omiten.
     */
    List<StockItem> findByIds(Collection<UUID> productIds);
}
