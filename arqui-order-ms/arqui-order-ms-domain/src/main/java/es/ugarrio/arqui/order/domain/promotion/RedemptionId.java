package es.ugarrio.arqui.order.domain.promotion;

import es.ugarrio.arqui.order.domain.exception.InvalidCouponDataException;
import com.github.f4b6a3.uuid.UuidCreator;

import java.util.UUID;

/** Identidad del canje. UUID v7, como el resto de identidades técnicas del micro. */
public record RedemptionId(UUID value) {

    public RedemptionId {
        if (value == null) {
            throw new InvalidCouponDataException("El id del canje es obligatorio");
        }
    }

    public static RedemptionId newId() {
        return new RedemptionId(UuidCreator.getTimeOrderedEpoch());
    }

    public static RedemptionId of(UUID value) {
        return new RedemptionId(value);
    }
}
