package com.arqui.order.application.cart.command;

import java.util.UUID;

public record RemoveCartLineCommand(String cartId, UUID productId) {
}
