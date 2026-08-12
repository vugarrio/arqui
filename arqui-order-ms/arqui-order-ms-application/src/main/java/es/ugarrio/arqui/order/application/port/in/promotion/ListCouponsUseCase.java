package es.ugarrio.arqui.order.application.port.in.promotion;

import es.ugarrio.arqui.order.application.promotion.result.CouponSummary;

import java.util.List;

/** UC-15: listado de administración con usos consumidos/restantes, más recientes primero. */
public interface ListCouponsUseCase {

    List<CouponSummary> execute();
}
