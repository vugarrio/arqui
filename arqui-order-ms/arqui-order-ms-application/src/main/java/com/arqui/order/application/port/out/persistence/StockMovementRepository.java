package com.arqui.order.application.port.out.persistence;

import com.arqui.order.domain.stock.StockMovement;

import java.util.List;

/** Libro de movimientos (I-11): solo se inserta, jamás se actualiza. Adapter: JdbcStockMovementRepository. */
public interface StockMovementRepository {

    void record(List<StockMovement> movements);
}
