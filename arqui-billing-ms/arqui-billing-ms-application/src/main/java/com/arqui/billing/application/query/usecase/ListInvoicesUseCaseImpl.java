package com.arqui.billing.application.query.usecase;

import com.arqui.billing.application.port.in.ListInvoicesUseCase;
import com.arqui.billing.application.port.out.InvoiceRepository;

// Sin @Service/@Transactional: bean y frontera transaccional en bootstrap (patrón user-ms).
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
