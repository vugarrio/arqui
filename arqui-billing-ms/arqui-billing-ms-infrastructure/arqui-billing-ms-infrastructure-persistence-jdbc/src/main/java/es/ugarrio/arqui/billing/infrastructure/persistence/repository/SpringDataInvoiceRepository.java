package es.ugarrio.arqui.billing.infrastructure.persistence.repository;

import es.ugarrio.arqui.billing.infrastructure.persistence.entity.InvoiceEntity;
import org.springframework.data.domain.Pageable;
import org.springframework.data.repository.ListCrudRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Repo interno de Spring Data — NO es el port: el port lo implementa JdbcInvoiceRepository. */
public interface SpringDataInvoiceRepository extends ListCrudRepository<InvoiceEntity, UUID> {

    Optional<InvoiceEntity> findByOrderId(UUID orderId);

    boolean existsByOrderId(UUID orderId);

    List<InvoiceEntity> findAllByOrderByIssuedAtDesc(Pageable pageable);
}
