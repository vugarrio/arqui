package es.ugarrio.arqui.billing.application.query.usecase;

import es.ugarrio.arqui.billing.application.port.in.GetInvoiceUseCase;
import es.ugarrio.arqui.billing.application.port.in.RenderInvoicePdfUseCase;
import es.ugarrio.arqui.billing.application.port.in.Requester;
import es.ugarrio.arqui.billing.application.port.out.InvoicePdfRenderer;
import es.ugarrio.arqui.billing.domain.model.Invoice;
import es.ugarrio.arqui.billing.domain.model.InvoiceId;

/**
 * Compone la consulta (misma visibilidad dueño/gestor que GetInvoiceUseCase — la regla
 * vive UNA vez) con el render bajo demanda (I-6): nada que persistir, nada que cachear.
 */
// Sin @Service ni @Transactional: consulta de solo lectura, el bean se declara en
// bootstrap sin proxy transaccional — no hay nada que necesite un commit atómico.
public class RenderInvoicePdfUseCaseImpl implements RenderInvoicePdfUseCase {

    private final GetInvoiceUseCase getInvoice;
    private final InvoicePdfRenderer pdfRenderer;

    public RenderInvoicePdfUseCaseImpl(GetInvoiceUseCase getInvoice, InvoicePdfRenderer pdfRenderer) {
        this.getInvoice = getInvoice;
        this.pdfRenderer = pdfRenderer;
    }

    @Override
    public PdfDocument render(InvoiceId id, Requester requester) {
        Invoice invoice = getInvoice.byId(id, requester);
        return new PdfDocument(invoice.number().formatted() + ".pdf", pdfRenderer.render(invoice));
    }
}
