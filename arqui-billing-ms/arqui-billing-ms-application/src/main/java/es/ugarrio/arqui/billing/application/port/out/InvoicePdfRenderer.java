package es.ugarrio.arqui.billing.application.port.out;

import es.ugarrio.arqui.billing.domain.model.Invoice;

/**
 * Render del PDF BAJO DEMANDA en cada descarga (F4B-A4, I-6): los datos son inmutables,
 * el render es determinista y regenerable — no se persiste binario jamás.
 */
public interface InvoicePdfRenderer {

    byte[] render(Invoice invoice);
}
