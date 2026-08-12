package es.ugarrio.arqui.order.domain.exception;

/**
 * Pedido inexistente — o existente pero de otro usuario: no se distingue a propósito
 * para no filtrar la existencia de pedidos ajenos. → 404
 */
public final class OrderNotFoundException extends OrderException {

    public OrderNotFoundException(String orderId) {
        super("Pedido no encontrado: " + orderId);
    }
}
