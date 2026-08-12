package es.ugarrio.arqui.order.domain.stock;

import es.ugarrio.arqui.order.domain.exception.InvalidOrderDataException;
import com.github.f4b6a3.uuid.UuidCreator;

import java.util.UUID;

/** Identidad del asiento del libro de movimientos. UUID v7, como el resto del micro (§9.1). */
public record StockMovementId(UUID value) {

    public StockMovementId {
        if (value == null) {
            throw new InvalidOrderDataException("El id del movimiento de stock es obligatorio");
        }
    }

    public static StockMovementId newId() {
        return new StockMovementId(UuidCreator.getTimeOrderedEpoch());
    }

    public static StockMovementId of(UUID value) {
        return new StockMovementId(value);
    }
}
