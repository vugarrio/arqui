package com.arqui.order.application.port.in.cart;

import com.arqui.order.application.cart.command.AddItemToCartCommand;
import com.arqui.order.application.cart.result.CartView;

/** UC-01: añadir producto al carrito. Valida contra la réplica (existe y comprable, I-15). */
public interface AddItemToCartUseCase {

    CartView execute(AddItemToCartCommand command);
}
