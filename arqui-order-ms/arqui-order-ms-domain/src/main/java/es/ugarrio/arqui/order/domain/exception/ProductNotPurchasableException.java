package es.ugarrio.arqui.order.domain.exception;

import java.util.List;
import java.util.UUID;

/**
 * Línea(s) con producto inexistente o no comprable en la réplica (I-15 en carrito,
 * I-16 en checkout). Lleva la lista completa de afectados: el cliente debe saber QUÉ
 * quitar, no descubrirlo línea a línea. → 422
 */
public final class ProductNotPurchasableException extends OrderException {

    private final List<UUID> productIds;

    public ProductNotPurchasableException(List<UUID> productIds) {
        super("Producto(s) no disponible(s) para compra: " + productIds);
        this.productIds = List.copyOf(productIds);
    }

    public List<UUID> productIds() {
        return productIds;
    }
}
