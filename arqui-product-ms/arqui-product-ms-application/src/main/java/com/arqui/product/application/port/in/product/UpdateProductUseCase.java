package com.arqui.product.application.port.in.product;

import com.arqui.product.application.product.command.UpdateProductCommand;
import com.arqui.product.application.product.result.ProductWithWarnings;

/** UC-02: edición de ficha en BORRADOR o PUBLICADO (emite ProductUpdated solo en PUBLICADO). */
public interface UpdateProductUseCase {
    ProductWithWarnings execute(UpdateProductCommand command);
}
