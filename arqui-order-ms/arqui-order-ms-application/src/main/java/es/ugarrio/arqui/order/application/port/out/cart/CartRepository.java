package es.ugarrio.arqui.order.application.port.out.cart;

import es.ugarrio.arqui.order.domain.cart.Cart;

import java.util.Optional;

/**
 * Carrito en Redis (y solo Redis): clave cart:{cartId}, TTL deslizante ~7 días (A-6).
 * CONTRATO DEL ADAPTER: save y findById renuevan el TTL (toda interacción cuenta);
 * delete, si hay transacción activa, se difiere a after-commit — que el checkout falle
 * al confirmar NO puede dejar al cliente sin carrito y sin pedido (diseño §4.2).
 */
public interface CartRepository {

    Optional<Cart> findById(String cartId);

    void save(Cart cart);

    void delete(String cartId);
}
