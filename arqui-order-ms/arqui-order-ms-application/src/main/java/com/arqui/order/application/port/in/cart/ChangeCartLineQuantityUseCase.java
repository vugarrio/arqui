package com.arqui.order.application.port.in.cart;

import com.arqui.order.application.cart.command.ChangeCartLineQuantityCommand;
import com.arqui.order.application.cart.result.CartView;

/** UC-03 (cambiar cantidad): cantidad absoluta > 0. Quitar es RemoveCartLineUseCase. */
public interface ChangeCartLineQuantityUseCase {

    CartView execute(ChangeCartLineQuantityCommand command);
}
