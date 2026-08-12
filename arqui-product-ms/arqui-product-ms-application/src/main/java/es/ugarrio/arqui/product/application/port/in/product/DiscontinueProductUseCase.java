package es.ugarrio.arqui.product.application.port.in.product;

import es.ugarrio.arqui.product.application.product.command.DiscontinueProductCommand;
import es.ugarrio.arqui.product.domain.model.Product;

/** UC-05: PUBLICADO → DESCATALOGADO (terminal). Emite ProductDiscontinued. */
public interface DiscontinueProductUseCase {
    Product execute(DiscontinueProductCommand command);
}
