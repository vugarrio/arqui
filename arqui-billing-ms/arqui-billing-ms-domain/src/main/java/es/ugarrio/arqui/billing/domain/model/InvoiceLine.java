package es.ugarrio.arqui.billing.domain.model;

import es.ugarrio.arqui.billing.domain.exception.InvalidInvoiceDataException;

import java.util.UUID;

/**
 * Línea de la factura: snapshot LITERAL de la línea del evento OrderPaid (I-4).
 * type/digitalAssetRef del evento NO se copian — irrelevantes para la factura (design.md §3).
 */
public record InvoiceLine(UUID productId, String sku, String name, int quantity, Money unitPrice) {

    public InvoiceLine {
        if (productId == null) {
            throw new InvalidInvoiceDataException("La línea requiere productId");
        }
        if (sku == null || sku.isBlank()) {
            throw new InvalidInvoiceDataException("La línea requiere sku");
        }
        if (name == null || name.isBlank()) {
            throw new InvalidInvoiceDataException("La línea requiere nombre");
        }
        if (quantity <= 0) {
            throw new InvalidInvoiceDataException("La cantidad debe ser positiva: " + quantity);
        }
        if (unitPrice == null) {
            throw new InvalidInvoiceDataException("La línea requiere precio unitario");
        }
    }
}
