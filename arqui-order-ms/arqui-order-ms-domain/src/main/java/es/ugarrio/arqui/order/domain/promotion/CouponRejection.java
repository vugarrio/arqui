package es.ugarrio.arqui.order.domain.promotion;

import es.ugarrio.arqui.order.domain.shared.Money;

/**
 * Motivo de negocio por el que un cupón no puede aplicarse. Es parte del contrato
 * (la web muestra mensajes distintos por motivo), no un detalle de error: por eso es
 * un sealed con datos y no un enum plano — MinimumNotReached lleva el mínimo exigido.
 * Lo devuelven tanto la consulta sin efectos (carrito) como el canje real (checkout).
 */
public sealed interface CouponRejection {

    /** Código estable del motivo para el contrato REST (la web mapea a mensajes). */
    String code();

    record NotFound() implements CouponRejection {
        @Override
        public String code() {
            return "NOT_FOUND";
        }
    }

    record Inactive() implements CouponRejection {
        @Override
        public String code() {
            return "INACTIVE";
        }
    }

    record NotYetValid() implements CouponRejection {
        @Override
        public String code() {
            return "NOT_YET_VALID";
        }
    }

    record Expired() implements CouponRejection {
        @Override
        public String code() {
            return "EXPIRED";
        }
    }

    record Exhausted() implements CouponRejection {
        @Override
        public String code() {
            return "EXHAUSTED";
        }
    }

    record AlreadyUsedByUser() implements CouponRejection {
        @Override
        public String code() {
            return "ALREADY_USED";
        }
    }

    record MinimumNotReached(Money minimum) implements CouponRejection {
        @Override
        public String code() {
            return "MINIMUM_NOT_REACHED";
        }
    }
}
