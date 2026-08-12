package es.ugarrio.arqui.order.application.promotion.usecase;

import es.ugarrio.arqui.order.application.port.in.promotion.ListCouponsUseCase;
import es.ugarrio.arqui.order.application.port.out.promotion.CouponRedemptionRepository;
import es.ugarrio.arqui.order.application.port.out.promotion.CouponRepository;
import es.ugarrio.arqui.order.application.promotion.result.CouponSummary;

import java.util.List;

/**
 * UC-15. Un COUNT por cupón: es un listado de administración (decenas de filas), no un
 * camino caliente — si algún día duele, se agrega en una query; hoy sería optimización
 * prematura.
 */
public class ListCouponsUseCaseImpl implements ListCouponsUseCase {

    private final CouponRepository couponRepository;
    private final CouponRedemptionRepository redemptionRepository;

    public ListCouponsUseCaseImpl(CouponRepository couponRepository,
                                  CouponRedemptionRepository redemptionRepository) {
        this.couponRepository = couponRepository;
        this.redemptionRepository = redemptionRepository;
    }

    @Override
    public List<CouponSummary> execute() {
        return couponRepository.findAllNewestFirst().stream()
                .map(coupon -> CouponSummary.from(coupon,
                        redemptionRepository.countActive(coupon.id())))
                .toList();
    }
}
