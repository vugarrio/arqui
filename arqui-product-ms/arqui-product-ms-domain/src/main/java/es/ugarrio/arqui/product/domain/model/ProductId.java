package es.ugarrio.arqui.product.domain.model;

import es.ugarrio.arqui.product.domain.exception.InvalidProductDataException;
import com.github.f4b6a3.uuid.UuidCreator;

import java.util.UUID;

/** Identidad técnica del producto. UUID v7 (time-ordered): amable con los índices B-tree. */
public record ProductId(UUID value) {

    public ProductId {
        if (value == null) {
            throw new InvalidProductDataException("El identificador de producto es obligatorio");
        }
    }

    public static ProductId newId() {
        return new ProductId(UuidCreator.getTimeOrderedEpoch());
    }

    public static ProductId of(String raw) {
        try {
            return new ProductId(UUID.fromString(raw));
        } catch (IllegalArgumentException e) {
            throw new InvalidProductDataException("Identificador de producto inválido: " + raw);
        }
    }
}
