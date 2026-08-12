package es.ugarrio.arqui.product.domain.exception;

import java.util.List;

/**
 * El producto no cumple la completitud comercial (I-4, I-5, I-6 estricta).
 * Lleva la lista de carencias: el CMS la muestra tal cual (flujo 2a-3a de UC-03).
 */
public final class ProductNotPublishableException extends ProductException {

    private final List<String> missingRequirements;

    public ProductNotPublishableException(List<String> missingRequirements) {
        super("El producto no cumple la completitud comercial: " + String.join(", ", missingRequirements));
        this.missingRequirements = List.copyOf(missingRequirements);
    }

    public List<String> missingRequirements() {
        return missingRequirements;
    }
}
