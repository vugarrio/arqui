package es.ugarrio.arqui.order.application.cart.command;

import java.util.UUID;

public record AddItemToCartCommand(String cartId, UUID productId, int quantity) {
}
