package es.ugarrio.arqui.order.application.port.out.persistence;

import es.ugarrio.arqui.order.domain.stock.StockMovement;

import java.util.List;

/** Libro de movimientos (I-11): solo se inserta, jamás se actualiza. Adapter: JdbcStockMovementRepository. */
public interface StockMovementRepository {

    void record(List<StockMovement> movements);
}
