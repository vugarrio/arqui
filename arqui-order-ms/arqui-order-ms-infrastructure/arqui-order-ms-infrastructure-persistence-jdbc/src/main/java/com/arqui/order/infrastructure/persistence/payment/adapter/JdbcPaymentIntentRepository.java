package com.arqui.order.infrastructure.persistence.payment.adapter;

import com.arqui.order.infrastructure.persistence.payment.entity.PaymentIntentEntity;
import com.arqui.order.infrastructure.persistence.payment.mapper.PaymentIntentPersistenceMapper;
import com.arqui.order.infrastructure.persistence.payment.repository.SpringDataPaymentIntentRepository;

import com.arqui.order.application.port.out.persistence.PaymentIntentRepository;
import com.arqui.order.domain.payment.PaymentAuditEntry;
import com.arqui.order.domain.payment.PaymentIntent;
import com.arqui.order.domain.payment.PaymentIntentId;
import com.arqui.order.domain.shared.OrderId;
import com.github.f4b6a3.uuid.UuidCreator;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.util.List;
import java.util.Optional;

/**
 * Adapter de persistencia del agregado PaymentIntent (SOLO lo usa el módulo payment, I-18).
 * save persiste la raíz pay_payment_intent y, con cada save, INSERTA los asientos que el
 * agregado extrae con pullAuditEntries() en pay_payment_event (append incremental: un
 * @MappedCollection borraría los ya persistidos porque el dominio los limpia tras cada save).
 */
@Repository
public class JdbcPaymentIntentRepository implements PaymentIntentRepository {

    private static final List<String> IN_FLIGHT = List.of("CREATED", "SUBMITTED");

    private static final String INSERT_EVENT_SQL = """
            INSERT INTO pay_payment_event (id, intent_id, type, raw_payload, created_at)
            VALUES (:id, :intentId, :type, :rawPayload::jsonb, :createdAt)
            """;

    private final SpringDataPaymentIntentRepository springDataRepository;
    private final NamedParameterJdbcTemplate jdbcTemplate;

    public JdbcPaymentIntentRepository(SpringDataPaymentIntentRepository springDataRepository,
                                       NamedParameterJdbcTemplate jdbcTemplate) {
        this.springDataRepository = springDataRepository;
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public PaymentIntent save(PaymentIntent intent) {
        // La versión viaja con el agregado (0 si es nuevo → INSERT; la cargada → UPDATE con
        // detección de conflicto). Spring Data JDBC la usa para decidir INSERT vs UPDATE porque
        // el @Id lo asigna el dominio (UUIDv7), no la BD.
        var saved = springDataRepository.save(PaymentIntentPersistenceMapper.toEntity(intent));
        // CRÍTICO para el doble save de StartPayment (create→submit sobre el MISMO objeto):
        // tras el INSERT la versión en memoria pasa a 1, así el segundo save es UPDATE, no INSERT.
        intent.applyPersistedVersion(saved.version());
        List<PaymentAuditEntry> entries = intent.pullAuditEntries();
        for (PaymentAuditEntry entry : entries) {
            jdbcTemplate.update(INSERT_EVENT_SQL, new MapSqlParameterSource()
                    .addValue("id", UuidCreator.getTimeOrderedEpoch())
                    .addValue("intentId", intent.id().value())
                    .addValue("type", entry.type().name())
                    .addValue("rawPayload", entry.rawPayload() == null ? null : quoted(entry.rawPayload()))
                    .addValue("createdAt", Timestamp.from(entry.occurredAt())));
        }
        return PaymentIntentPersistenceMapper.toDomain(saved);
    }

    @Override
    public Optional<PaymentIntent> findById(PaymentIntentId id) {
        return springDataRepository.findById(id.value()).map(PaymentIntentPersistenceMapper::toDomain);
    }

    @Override
    public Optional<PaymentIntent> findByIdempotencyKey(String idempotencyKey) {
        return springDataRepository.findByIdempotencyKey(idempotencyKey)
                .map(PaymentIntentPersistenceMapper::toDomain);
    }

    @Override
    public Optional<PaymentIntent> findInFlightByOrderId(OrderId orderId) {
        return springDataRepository.findByOrderIdAndStatusIn(orderId.value(), IN_FLIGHT).stream()
                .findFirst()
                .map(PaymentIntentPersistenceMapper::toDomain);
    }

    @Override
    public int countByOrderId(OrderId orderId) {
        return springDataRepository.countByOrderId(orderId.value());
    }

    /**
     * El raw_payload del banco es texto arbitrario; se envuelve como string JSON para la
     * columna jsonb (el callback crudo puede no ser JSON válido — se guarda tal cual llegó).
     */
    private static String quoted(String raw) {
        var escaped = raw.replace("\\", "\\\\").replace("\"", "\\\"")
                .replace("\n", "\\n").replace("\r", "\\r").replace("\t", "\\t");
        return "\"" + escaped + "\"";
    }
}
