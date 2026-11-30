package es.ugarrio.arqui.order.application.cart.command;

import java.util.UUID;

public record RemoveCartLineCommand(String cartId, UUID productId) {
}
