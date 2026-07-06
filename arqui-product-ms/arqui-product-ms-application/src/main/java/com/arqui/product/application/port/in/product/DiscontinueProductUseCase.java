package com.arqui.product.application.port.in.product;

import com.arqui.product.application.product.command.DiscontinueProductCommand;
import com.arqui.product.domain.model.Product;

/** UC-05: PUBLICADO → DESCATALOGADO (terminal). Emite ProductDiscontinued. */
public interface DiscontinueProductUseCase {
    Product execute(DiscontinueProductCommand command);
}
