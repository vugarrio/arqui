package es.ugarrio.arqui.product.application.port.in.product;

import es.ugarrio.arqui.product.application.product.command.ChangePriceCommand;
import es.ugarrio.arqui.product.domain.model.Product;

/** UC-04: nuevo precio vigente (historial I-7). Emite PriceChanged solo en PUBLICADO. */
public interface ChangePriceUseCase {
    Product execute(ChangePriceCommand command);
}
