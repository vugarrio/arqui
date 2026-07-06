package com.arqui.product.application.product.command;

import com.arqui.product.domain.model.ProductId;

/** UC-05. reason es opcional. */
public record DiscontinueProductCommand(ProductId productId, String reason) {
}
