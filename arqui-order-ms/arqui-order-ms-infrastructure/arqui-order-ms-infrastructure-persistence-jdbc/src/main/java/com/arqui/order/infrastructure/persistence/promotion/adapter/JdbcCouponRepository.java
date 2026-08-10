package com.arqui.order.infrastructure.persistence.promotion.adapter;

import com.arqui.order.application.port.out.promotion.CouponRepository;
import com.arqui.order.domain.promotion.Coupon;
import com.arqui.order.infrastructure.persistence.promotion.mapper.PromotionPersistenceMapper;
import com.arqui.order.infrastructure.persistence.promotion.repository.SpringDataCouponRepository;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Adapter de persistencia del cupón (tablas promo_*, I-25).
 *
 * Lock pesimista (D-F4-2, I-20): SELECT id ... FOR UPDATE sobre promo_coupon serializa
 * los canjes del mismo cupón — el COUNT de canjes activos leído después es consistente.
 * Mismo patrón que stock_item (decisión 5 de fase 2). Orden de locks del checkout:
 * cupón ANTES que stock (lo garantiza el orden de llamadas en CheckoutUseCaseImpl).
 */
@Repository
public class JdbcCouponRepository implements CouponRepository {

    private final SpringDataCouponRepository springDataRepository;
    private final NamedParameterJdbcTemplate jdbcTemplate;

    public JdbcCouponRepository(SpringDataCouponRepository springDataRepository,
                                NamedParameterJdbcTemplate jdbcTemplate) {
        this.springDataRepository = springDataRepository;
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public Coupon save(Coupon coupon) {
        var saved = springDataRepository.save(PromotionPersistenceMapper.toEntity(coupon));
        coupon.applyPersistedVersion(saved.version());
        return PromotionPersistenceMapper.toDomain(saved);
    }

    @Override
    public Optional<Coupon> findByCode(String code) {
        return springDataRepository.findByCode(code).map(PromotionPersistenceMapper::toDomain);
    }

    @Override
    public Optional<Coupon> findByCodeLocking(String code) {
        if (!TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException(
                    "findByCodeLocking exige una transacción activa: el FOR UPDATE no serializa nada sin ella");
        }
        var locked = jdbcTemplate.queryForList(
                "SELECT id FROM promo_coupon WHERE code = :code FOR UPDATE",
                new MapSqlParameterSource("code", code), UUID.class);
        if (locked.isEmpty()) {
            return Optional.empty();
        }
        return springDataRepository.findById(locked.getFirst())
                .map(PromotionPersistenceMapper::toDomain);
    }

    @Override
    public boolean existsByCode(String code) {
        return springDataRepository.existsByCode(code);
    }

    @Override
    public List<Coupon> findAllNewestFirst() {
        return springDataRepository.findAllByOrderByCreatedAtDesc().stream()
                .map(PromotionPersistenceMapper::toDomain)
                .toList();
    }
}
