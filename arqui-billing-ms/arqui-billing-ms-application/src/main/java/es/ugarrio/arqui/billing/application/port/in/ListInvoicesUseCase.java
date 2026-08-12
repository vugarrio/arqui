package es.ugarrio.arqui.billing.application.port.in;

import es.ugarrio.arqui.billing.domain.model.Invoice;

import java.util.List;

/**
 * Listado paginado para el CMS, orden por emisión descendente. SOLO gestor: el 403 de
 * quien no lo es se corta en el controller (@PreAuthorize), no aquí.
 */
public interface ListInvoicesUseCase {

    InvoicePage list(int page, int size);

    record InvoicePage(List<Invoice> content, int page, int size, long totalElements, int totalPages) {
    }
}
