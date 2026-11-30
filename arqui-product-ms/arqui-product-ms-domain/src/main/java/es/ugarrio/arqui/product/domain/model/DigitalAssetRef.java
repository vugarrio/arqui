package es.ugarrio.arqui.product.domain.model;

import es.ugarrio.arqui.product.domain.exception.InvalidProductDataException;

/**
 * Referencia del artefacto de entrega de un producto DIGITAL (I-5). product-ms solo
 * guarda la referencia; la entrega es de notification-ms.
 */
public record DigitalAssetRef(String value) {

    public DigitalAssetRef {
        if (value == null || value.isBlank()) {
            throw new InvalidProductDataException("La referencia del artefacto digital no puede estar vacía");
        }
    }
}
