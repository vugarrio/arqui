package es.ugarrio.arqui.billing.application.port.out;

import es.ugarrio.arqui.billing.domain.model.Invoice;
import es.ugarrio.arqui.billing.domain.model.InvoiceId;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Port out de persistencia del agregado Invoice (insert-only: la factura jamás se actualiza, I-3). */
public interface InvoiceRepository {

    Invoice save(Invoice invoice);

    Optional<Invoice> findById(InvoiceId id);

    Optional<Invoice> findByOrderId(UUID orderId);

    boolean existsByOrderId(UUID orderId);

    /** Listado del gestor (CMS), orden por emisión descendente. */
    List<Invoice> findPage(int page, int size);

    long count();
}
