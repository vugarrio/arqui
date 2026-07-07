package com.arqui.order.application.cart.command;

import java.util.UUID;

public record AddItemToCartCommand(String cartId, UUID productId, int quantity) {
}
