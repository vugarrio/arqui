package es.ugarrio.arqui.billing.domain.model;

import es.ugarrio.arqui.billing.domain.exception.InvalidInvoiceDataException;

/**
 * Datos del emisor CONGELADOS en la factura al emitir (analysis §5): si la configuración
 * del micro cambia después, las facturas ya emitidas no cambian (I-3).
 */
public record SellerSnapshot(String legalName, String taxId, String address) {

    public SellerSnapshot {
        if (legalName == null || legalName.isBlank()) {
            throw new InvalidInvoiceDataException("El emisor requiere razón social");
        }
        if (taxId == null || taxId.isBlank()) {
            throw new InvalidInvoiceDataException("El emisor requiere NIF");
        }
        if (address == null || address.isBlank()) {
            throw new InvalidInvoiceDataException("El emisor requiere dirección");
        }
    }
}
