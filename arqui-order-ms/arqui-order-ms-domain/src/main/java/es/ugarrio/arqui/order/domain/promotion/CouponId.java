package es.ugarrio.arqui.order.domain.promotion;

import es.ugarrio.arqui.order.domain.exception.InvalidCouponDataException;
import com.github.f4b6a3.uuid.UuidCreator;

import java.util.UUID;

/** Identidad del cupón. UUID v7: time-ordered, eficiente en índices B-tree. */
public record CouponId(UUID value) {

    public CouponId {
        if (value == null) {
            throw new InvalidCouponDataException("El id del cupón es obligatorio");
        }
    }

    public static CouponId newId() {
        return new CouponId(UuidCreator.getTimeOrderedEpoch());
    }

    public static CouponId of(UUID value) {
        return new CouponId(value);
    }
}
