package es.ugarrio.arqui.order.application.port.in.stock;

import es.ugarrio.arqui.order.domain.stock.StockItem;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

/**
 * Backoffice (fase 4): existencias de un lote de productos. Devuelve solo los que tienen
 * ficha de stock (digitales e ids desconocidos se omiten — el CMS pinta "—").
 */
public interface GetStockLevelsUseCase {

    List<StockItem> execute(Collection<UUID> productIds);
}
