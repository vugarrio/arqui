package es.ugarrio.arqui.order.application.port.out.promotion;

import es.ugarrio.arqui.order.domain.promotion.Coupon;

import java.util.List;
import java.util.Optional;

/**
 * Adapter: JdbcCouponRepository (submódulo infrastructure-promotion; tablas promo_*, I-25).
 */
public interface CouponRepository {

    Coupon save(Coupon coupon);

    /** Lectura simple, sin lock: consulta sin efectos del carrito (D-F4-3). */
    Optional<Coupon> findByCode(String code);

    /**
     * D-F4-2 (I-20 bajo campaña): SELECT … FOR UPDATE sobre promo_coupon — serializa los
     * canjes del mismo cupón. CONTRATO de orden de locks en el checkout: el cupón se
     * bloquea ANTES que el stock (orden global fijo = cero interbloqueos nuevos).
     */
    Optional<Coupon> findByCodeLocking(String code);

    boolean existsByCode(String code);

    /** Listado de administración (UC-15), más recientes primero. */
    List<Coupon> findAllNewestFirst();
}
