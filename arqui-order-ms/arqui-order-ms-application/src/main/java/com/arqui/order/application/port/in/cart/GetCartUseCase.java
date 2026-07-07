package com.arqui.order.application.port.in.cart;

import com.arqui.order.application.cart.result.CartView;

/**
 * UC-02: ver carrito. Proyección líneas × precio VIVO de la réplica (el carrito no
 * congela precios); señaliza las líneas no comprables (validación perezosa, flujo 2e).
 */
public interface GetCartUseCase {

    CartView execute(String cartId);
}
