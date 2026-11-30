package es.ugarrio.arqui.billing.application.query.usecase;

import es.ugarrio.arqui.billing.application.port.in.GetInvoiceUseCase;
import es.ugarrio.arqui.billing.application.port.in.Requester;
import es.ugarrio.arqui.billing.application.port.out.InvoiceRepository;
import es.ugarrio.arqui.billing.domain.exception.InvoiceNotFoundException;
import es.ugarrio.arqui.billing.domain.model.Invoice;
import es.ugarrio.arqui.billing.domain.model.InvoiceId;

import java.util.Optional;
import java.util.UUID;

// Sin @Service ni @Transactional: consulta de solo lectura, el bean se declara en
// bootstrap sin proxy transaccional — no hay nada que necesite un commit atómico.
public class GetInvoiceUseCaseImpl implements GetInvoiceUseCase {

    private final InvoiceRepository invoiceRepository;

    public GetInvoiceUseCaseImpl(InvoiceRepository invoiceRepository) {
        this.invoiceRepository = invoiceRepository;
    }

    @Override
    public Invoice byId(InvoiceId id, Requester requester) {
        return visibleOrNotFound(invoiceRepository.findById(id), requester, id.value().toString());
    }

    @Override
    public Invoice byOrderId(UUID orderId, Requester requester) {
        return visibleOrNotFound(invoiceRepository.findByOrderId(orderId), requester, "pedido " + orderId);
    }

    /** Inexistente y "de otro" responden igual (404): no se filtra existencia (design.md §6). */
    private static Invoice visibleOrNotFound(Optional<Invoice> found, Requester requester, String reference) {
        return found
                .filter(invoice -> requester.canSee(invoice.userId()))
                .orElseThrow(() -> new InvoiceNotFoundException(reference));
    }
}
