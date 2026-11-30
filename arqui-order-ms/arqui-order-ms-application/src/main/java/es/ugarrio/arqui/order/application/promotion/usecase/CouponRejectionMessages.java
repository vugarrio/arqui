package es.ugarrio.arqui.order.application.promotion.usecase;

import es.ugarrio.arqui.order.domain.promotion.CouponRejection;

/**
 * Mapeo sealed → (código plano, mensaje) para cruzar la frontera I-25: fuera del módulo
 * solo viajan Strings. Switch exhaustivo sin default: un motivo nuevo rompe la compilación
 * aquí, que es exactamente el aviso que queremos.
 */
final class CouponRejectionMessages {

    private CouponRejectionMessages() {
    }

    static String message(CouponRejection reason, String code) {
        return switch (reason) {
            case CouponRejection.NotFound() -> "El cupón " + code + " no existe";
            case CouponRejection.Inactive() -> "El cupón " + code + " ya no está activo";
            case CouponRejection.NotYetValid() -> "El cupón " + code + " aún no es válido";
            case CouponRejection.Expired() -> "El cupón " + code + " ha caducado";
            case CouponRejection.Exhausted() -> "El cupón " + code + " se ha agotado";
            case CouponRejection.AlreadyUsedByUser() -> "Ya has usado el cupón " + code;
            case CouponRejection.MinimumNotReached(var minimum) ->
                    "El cupón " + code + " exige una compra mínima de " + minimum.amount() + " €";
        };
    }
}
