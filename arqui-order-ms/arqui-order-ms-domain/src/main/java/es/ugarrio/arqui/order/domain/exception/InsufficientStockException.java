package es.ugarrio.arqui.order.domain.exception;

import java.util.UUID;

/**
 * No hay disponible suficiente para reservar (I-7). Indica qué producto y cuánto hay:
 * el checkout es todo-o-nada (I-6) y el cliente necesita saber dónde ajustar. → 409
 */
public final class InsufficientStockException extends OrderException {

    private final UUID productId;
    private final int requested;
    private final int available;

    public InsufficientStockException(UUID productId, int requested, int available) {
        super("Stock insuficiente para " + productId + ": pedido " + requested
                + ", disponible " + available + " (I-7)");
        this.productId = productId;
        this.requested = requested;
        this.available = available;
    }

    public UUID productId() {
        return productId;
    }

    public int requested() {
        return requested;
    }

    public int available() {
        return available;
    }
}
