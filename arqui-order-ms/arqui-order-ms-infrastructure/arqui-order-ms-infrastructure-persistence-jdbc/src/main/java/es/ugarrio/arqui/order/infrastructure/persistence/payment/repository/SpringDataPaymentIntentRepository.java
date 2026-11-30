package es.ugarrio.arqui.order.infrastructure.persistence.payment.repository;

import es.ugarrio.arqui.order.infrastructure.persistence.payment.entity.PaymentIntentEntity;

import org.springframework.data.repository.CrudRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Repositorio interno del agregado PaymentIntent (SOLO lo usa el módulo payment, I-18).
 * Los estados EN CURSO (CREATED/SUBMITTED) e in-flight se resuelven con derived queries;
 * la unicidad de un intento en vuelo por pedido la respalda un índice parcial en BD (I-12).
 */
public interface SpringDataPaymentIntentRepository extends CrudRepository<PaymentIntentEntity, UUID> {

    Optional<PaymentIntentEntity> findByIdempotencyKey(String idempotencyKey);

    List<PaymentIntentEntity> findByOrderIdAndStatusIn(UUID orderId, List<String> statuses);

    int countByOrderId(UUID orderId);
}
