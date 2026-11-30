package es.ugarrio.arqui.order.domain.payment;

import es.ugarrio.arqui.order.domain.exception.InvalidOrderDataException;
import com.github.f4b6a3.uuid.UuidCreator;

import java.util.UUID;

/** Identidad del intento de pago (UUID v7, time-ordered). */
public record PaymentIntentId(UUID value) {

    public PaymentIntentId {
        if (value == null) {
            throw new InvalidOrderDataException("El id del intento de pago es obligatorio");
        }
    }

    public static PaymentIntentId newId() {
        return new PaymentIntentId(UuidCreator.getTimeOrderedEpoch());
    }

    public static PaymentIntentId of(UUID value) {
        return new PaymentIntentId(value);
    }
}
