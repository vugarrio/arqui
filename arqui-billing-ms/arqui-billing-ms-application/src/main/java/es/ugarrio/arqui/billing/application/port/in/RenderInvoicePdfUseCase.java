package es.ugarrio.arqui.billing.application.port.in;

import es.ugarrio.arqui.billing.domain.model.InvoiceId;

/**
 * Descarga del PDF (dueño o gestor): misma visibilidad que GetInvoiceUseCase, render
 * bajo demanda vía el port InvoicePdfRenderer (I-6: nunca se persiste binario).
 */
public interface RenderInvoicePdfUseCase {

    PdfDocument render(InvoiceId id, Requester requester);

    /** filename listo para Content-Disposition: {@code F2026-000123.pdf}. */
    record PdfDocument(String filename, byte[] content) {
    }
}
