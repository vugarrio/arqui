package es.ugarrio.arqui.billing.application.query.usecase;

import es.ugarrio.arqui.billing.application.port.in.ListInvoicesUseCase;
import es.ugarrio.arqui.billing.application.port.out.InvoiceRepository;

// Sin @Service ni @Transactional: consulta de solo lectura, el bean se declara en
// bootstrap sin proxy transaccional — no hay nada que necesite un commit atómico.
public class ListInvoicesUseCaseImpl implements ListInvoicesUseCase {

    private final InvoiceRepository invoiceRepository;

    public ListInvoicesUseCaseImpl(InvoiceRepository invoiceRepository) {
        this.invoiceRepository = invoiceRepository;
    }

    @Override
    public InvoicePage list(int page, int size) {
        int safePage = Math.max(page, 0);
        int safeSize = Math.clamp(size, 1, 100);
        long totalElements = invoiceRepository.count();
        int totalPages = (int) Math.ceilDiv(totalElements, safeSize);
        return new InvoicePage(invoiceRepository.findPage(safePage, safeSize),
                safePage, safeSize, totalElements, totalPages);
    }
}
