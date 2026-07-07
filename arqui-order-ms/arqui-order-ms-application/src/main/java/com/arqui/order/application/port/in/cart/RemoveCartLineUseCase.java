package com.arqui.order.application.port.in.cart;

import com.arqui.order.application.cart.command.RemoveCartLineCommand;
import com.arqui.order.application.cart.result.CartView;

/** UC-03 (quitar línea): quitar la última deja carrito vacío, estado válido. */
public interface RemoveCartLineUseCase {

    CartView execute(RemoveCartLineCommand command);
}
