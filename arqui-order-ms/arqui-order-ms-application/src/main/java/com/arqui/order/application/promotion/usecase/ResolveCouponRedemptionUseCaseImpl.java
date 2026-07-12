package com.arqui.order.application.promotion.usecase;

import com.arqui.order.application.port.in.promotion.ResolveCouponRedemptionUseCase;
import com.arqui.order.application.port.out.promotion.CouponRedemptionRepository;
import com.arqui.order.domain.shared.OrderId;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Clock;

/**
 * UC-19: no-op si el pedido no llevó cupón (findByOrderId vacío) y no-op si el canje ya
 * está resuelto (idempotencia del dominio) — los llamantes no preguntan antes, y la
 * carrera timer/callback no tumba ninguna de las dos transacciones.
 */
public class ResolveCouponRedemptionUseCaseImpl implements ResolveCouponRedemptionUseCase {

    private static final Logger log = LoggerFactory.getLogger(ResolveCouponRedemptionUseCaseImpl.class);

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
