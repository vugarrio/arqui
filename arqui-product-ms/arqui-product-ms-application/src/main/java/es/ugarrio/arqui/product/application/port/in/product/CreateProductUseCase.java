package es.ugarrio.arqui.product.application.port.in.product;

import es.ugarrio.arqui.product.application.product.command.CreateProductCommand;
import es.ugarrio.arqui.product.application.product.result.ProductWithWarnings;

/** UC-01: alta de ficha en BORRADOR. Sin evento externo. */
public interface CreateProductUseCase {
    ProductWithWarnings execute(CreateProductCommand command);
}
