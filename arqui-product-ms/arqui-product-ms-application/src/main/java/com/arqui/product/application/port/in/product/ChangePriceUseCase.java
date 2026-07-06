package com.arqui.product.application.port.in.product;

import com.arqui.product.application.product.command.ChangePriceCommand;
import com.arqui.product.domain.model.Product;

/** UC-04: nuevo precio vigente (historial I-7). Emite PriceChanged solo en PUBLICADO. */
public interface ChangePriceUseCase {
    Product execute(ChangePriceCommand command);
}
