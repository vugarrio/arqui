package es.ugarrio.arqui.order.application.promotion.usecase;

import es.ugarrio.arqui.order.application.port.in.promotion.ResolveCouponRedemptionUseCase;
import es.ugarrio.arqui.order.application.port.out.promotion.CouponRedemptionRepository;
import es.ugarrio.arqui.order.domain.shared.OrderId;

import java.time.Clock;

import lombok.extern.slf4j.Slf4j;

/**
 * UC-19: no-op si el pedido no llevó cupón (findByOrderId vacío) y no-op si el canje ya
 * está resuelto (idempotencia del dominio) — los llamantes no preguntan antes, y la
 * carrera timer/callback no tumba ninguna de las dos transacciones.
 */
@Slf4j
public class ResolveCouponRedemptionUseCaseImpl implements ResolveCouponRedemptionUseCase {

    private final CouponRedemptionRepository redemptionRepository;
    private final Clock clock;

    public ResolveCouponRedemptionUseCaseImpl(CouponRedemptionRepository redemptionRepository,
                                              Clock clock) {
        this.redemptionRepository = redemptionRepository;
        this.clock = clock;
    }

    @Override
    public void confirm(OrderId orderId) {
        redemptionRepository.findByOrderId(orderId).ifPresent(redemption -> {
            redemption.confirm(clock.instant());
            redemptionRepository.save(redemption);
            log.info("Canje de cupón confirmado (PAID) para pedido {}", orderId.value());
        });
    }

    @Override
    public void release(OrderId orderId) {
        redemptionRepository.findByOrderId(orderId).ifPresent(redemption -> {
            redemption.release(clock.instant());
            redemptionRepository.save(redemption);
            log.info("Canje de cupón liberado para pedido {}", orderId.value());
        });
    }
}
