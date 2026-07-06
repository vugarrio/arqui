package com.arqui.product.application.port.in.product;

import com.arqui.product.application.product.command.CreateProductCommand;
import com.arqui.product.application.product.result.ProductWithWarnings;

/** UC-01: alta de ficha en BORRADOR. Sin evento externo. */
public interface CreateProductUseCase {
    ProductWithWarnings execute(CreateProductCommand command);
}
