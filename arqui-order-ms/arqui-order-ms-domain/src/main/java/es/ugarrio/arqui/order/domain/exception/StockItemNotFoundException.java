package es.ugarrio.arqui.order.domain.exception;

import java.util.UUID;

/**
 * No existe StockItem para el producto: o no es físico, o su ProductPublished aún no se
 * consumió (la réplica va por detrás, consistencia eventual aceptada). → 404
 */
public final class StockItemNotFoundException extends OrderException {

    public StockItemNotFoundException(UUID productId) {
        super("No existe stock para el producto: " + productId);
    }
}
