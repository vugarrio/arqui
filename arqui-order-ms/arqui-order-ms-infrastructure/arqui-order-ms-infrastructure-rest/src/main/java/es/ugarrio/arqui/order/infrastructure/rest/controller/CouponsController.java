package es.ugarrio.arqui.order.infrastructure.rest.controller;

import es.ugarrio.arqui.order.application.port.in.promotion.CreateCouponUseCase;
import es.ugarrio.arqui.order.application.port.in.promotion.DeactivateCouponUseCase;
import es.ugarrio.arqui.order.application.port.in.promotion.ListCouponsUseCase;
import es.ugarrio.arqui.order.application.promotion.command.CreateCouponCommand;
import es.ugarrio.arqui.order.application.promotion.result.CouponSummary;
import es.ugarrio.arqui.order.domain.shared.Money;
import es.ugarrio.arqui.platform.security.CurrentUser;
import es.ugarrio.arqui.order.infrastructure.rest.api.CouponsApi;
import es.ugarrio.arqui.order.infrastructure.rest.model.CouponResponse;
import es.ugarrio.arqui.order.infrastructure.rest.model.CreateCouponRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.net.URI;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

/**
 * Superficie de administración de cupones (ROLE_ADMIN, D-F4-5). Habla con el módulo
 * promotion SOLO por sus ports in y DTOs planos (I-25) — este controller no conoce
 * Coupon ni DiscountType.
 */
@RestController
public class CouponsController implements CouponsApi {

    private final CreateCouponUseCase createCouponUseCase;
    private final DeactivateCouponUseCase deactivateCouponUseCase;
    private final ListCouponsUseCase listCouponsUseCase;

    public CouponsController(CreateCouponUseCase createCouponUseCase,
                             DeactivateCouponUseCase deactivateCouponUseCase,
                             ListCouponsUseCase listCouponsUseCase) {
        this.createCouponUseCase = createCouponUseCase;
        this.deactivateCouponUseCase = deactivateCouponUseCase;
        this.listCouponsUseCase = listCouponsUseCase;
    }

    @Override
    public ResponseEntity<CouponResponse> createCoupon(CreateCouponRequest request) {
        var command = new CreateCouponCommand(
                request.getCode(),
                request.getType().getValue(),
                BigDecimal.valueOf(request.getValue()),
                request.getMinOrderAmount() == null ? null
                        : Money.of(BigDecimal.valueOf(request.getMinOrderAmount().getAmount())
                                .setScale(2, java.math.RoundingMode.HALF_UP),
                        request.getMinOrderAmount().getCurrency()),
                request.getValidFrom().toInstant(),
                request.getValidUntil().toInstant(),
                request.getMaxRedemptions(),
                CurrentUser.fromContext().userId());
        var created = createCouponUseCase.execute(command);
        return ResponseEntity.created(URI.create("/api/coupons/" + created.code()))
                .body(toResponse(created));
    }

    @Override
    public ResponseEntity<List<CouponResponse>> listCoupons() {
        return ResponseEntity.ok(listCouponsUseCase.execute().stream()
                .map(CouponsController::toResponse)
                .toList());
    }

    @Override
    public ResponseEntity<CouponResponse> deactivateCoupon(String code) {
        return ResponseEntity.status(HttpStatus.OK)
                .body(toResponse(deactivateCouponUseCase.execute(code)));
    }

    private static CouponResponse toResponse(CouponSummary summary) {
        var dto = new CouponResponse();
        dto.setId(summary.id());
        dto.setCode(summary.code());
        dto.setType(CouponResponse.TypeEnum.fromValue(summary.type()));
        dto.setValue(summary.value().doubleValue());
        if (summary.minOrderAmount() != null) {
            var min = new es.ugarrio.arqui.order.infrastructure.rest.model.Money();
            min.setAmount(summary.minOrderAmount().amount().doubleValue());
            min.setCurrency(summary.minOrderAmount().currency());
            dto.setMinOrderAmount(min);
        }
        dto.setValidFrom(toOffset(summary.validFrom()));
        dto.setValidUntil(toOffset(summary.validUntil()));
        dto.setMaxRedemptions(summary.maxRedemptions());
        dto.setActive(summary.active());
        dto.setActiveRedemptions((int) summary.activeRedemptions());
        dto.setRemainingRedemptions(summary.maxRedemptions() == null ? null
                : (int) Math.max(0, summary.maxRedemptions() - summary.activeRedemptions()));
        dto.setCreatedAt(toOffset(summary.createdAt()));
        return dto;
    }

    private static OffsetDateTime toOffset(java.time.Instant instant) {
        return instant.atOffset(ZoneOffset.UTC);
    }
}
