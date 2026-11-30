package es.ugarrio.arqui.product.application.product.command;

import es.ugarrio.arqui.product.domain.model.ProductId;

import java.math.BigDecimal;

/** UC-04: nuevo precio vigente con motivo y autor (historial: quién, cuándo, por qué). */
public record ChangePriceCommand(
        ProductId productId,
        BigDecimal amount,
        String currency,
        String reason,
        String actorId) {
}
