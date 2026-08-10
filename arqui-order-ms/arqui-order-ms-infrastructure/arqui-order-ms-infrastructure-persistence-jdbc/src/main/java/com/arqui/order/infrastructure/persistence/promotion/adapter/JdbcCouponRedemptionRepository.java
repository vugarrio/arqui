package com.arqui.order.infrastructure.persistence.promotion.adapter;

import com.arqui.order.application.port.out.promotion.CouponRedemptionRepository;
import com.arqui.order.domain.promotion.CouponId;
import com.arqui.order.domain.promotion.CouponRedemption;
import com.arqui.order.domain.shared.OrderId;
import com.arqui.order.infrastructure.persistence.promotion.mapper.PromotionPersistenceMapper;
import com.arqui.order.infrastructure.persistence.promotion.repository.SpringDataCouponRedemptionRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

/** Adapter de persistencia del canje (promo_redemption, I-25). */
@Repository
public class JdbcCouponRedemptionRepository implements CouponRedemptionRepository {

    private final SpringDataCouponRedemptionRepository springDataRepository;

    public JdbcCouponRedemptionRepository(SpringDataCouponRedemptionRepository springDataRepository) {
        this.springDataRepository = springDataRepository;
    }

    @Override
    public CouponRedemption save(CouponRedemption redemption) {
        var saved = springDataRepository.save(PromotionPersistenceMapper.toEntity(redemption));
        redemption.applyPersistedVersion(saved.version());
        return PromotionPersistenceMapper.toDomain(saved);
    }

    @Override
    public Optional<CouponRedemption> findByOrderId(OrderId orderId) {
        return springDataRepository.findByOrderId(orderId.value())
                .map(PromotionPersistenceMapper::toDomain);
    }

    @Override
    public long countActive(CouponId couponId) {
        return springDataRepository.countActive(couponId.value());
    }

    @Override
    public boolean existsActiveForUser(CouponId couponId, UUID userId) {
        return springDataRepository.existsActiveForUser(couponId.value(), userId);
    }
}
