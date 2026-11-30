package es.ugarrio.arqui.billing.infrastructure.persistence.adapter;

import es.ugarrio.arqui.billing.application.port.out.InvoiceRepository;
import es.ugarrio.arqui.billing.domain.model.Invoice;
import es.ugarrio.arqui.billing.domain.model.InvoiceId;
import es.ugarrio.arqui.billing.infrastructure.persistence.mapper.InvoicePersistenceMapper;
import es.ugarrio.arqui.billing.infrastructure.persistence.repository.SpringDataInvoiceRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.jdbc.core.JdbcAggregateTemplate;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Adapter del port InvoiceRepository. Escritura con JdbcAggregateTemplate.insert() a
 * propósito: el agregado es insert-only (I-3) y no lleva @Version — save() intentaría
 * un UPDATE al ver el id ya asignado. La violación de uq_invoice_order (I-2) sube como
 * DuplicateKeyException y hace rollback de toda la emisión (número incluido).
 */
@Component
public class JdbcInvoiceRepository implements InvoiceRepository {

    private final SpringDataInvoiceRepository springDataRepository;
    private final JdbcAggregateTemplate aggregateTemplate;

    public JdbcInvoiceRepository(SpringDataInvoiceRepository springDataRepository,
                                 JdbcAggregateTemplate aggregateTemplate) {
        this.springDataRepository = springDataRepository;
        this.aggregateTemplate = aggregateTemplate;
    }

    @Override
    public Invoice save(Invoice invoice) {
        aggregateTemplate.insert(InvoicePersistenceMapper.toEntity(invoice));
        return invoice;
    }

    @Override
    public Optional<Invoice> findById(InvoiceId id) {
        return springDataRepository.findById(id.value()).map(InvoicePersistenceMapper::toDomain);
    }

    @Override
    public Optional<Invoice> findByOrderId(UUID orderId) {
        return springDataRepository.findByOrderId(orderId).map(InvoicePersistenceMapper::toDomain);
    }

    @Override
    public boolean existsByOrderId(UUID orderId) {
        return springDataRepository.existsByOrderId(orderId);
    }

    @Override
    public List<Invoice> findPage(int page, int size) {
        return springDataRepository.findAllByOrderByIssuedAtDesc(PageRequest.of(page, size)).stream()
                .map(InvoicePersistenceMapper::toDomain)
                .toList();
    }

    @Override
    public long count() {
        return springDataRepository.count();
    }
}
