package es.ugarrio.arqui.product.application.product.command;

import es.ugarrio.arqui.product.domain.model.ProductId;

/** UC-05. reason es opcional. */
public record DiscontinueProductCommand(ProductId productId, String reason) {
}
