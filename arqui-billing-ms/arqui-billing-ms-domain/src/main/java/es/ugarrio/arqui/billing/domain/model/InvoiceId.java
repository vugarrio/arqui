package es.ugarrio.arqui.billing.domain.model;

import es.ugarrio.arqui.billing.domain.exception.InvalidInvoiceDataException;
import com.github.f4b6a3.uuid.UuidCreator;

import java.util.UUID;

/** Identidad técnica de la factura. UUID v7 (time-ordered): generada en dominio, nunca por la BD. */
public record InvoiceId(UUID value) {

    public InvoiceId {
        if (value == null) {
            throw new InvalidInvoiceDataException("El id de la factura es obligatorio");
        }
    }

    public static InvoiceId generate() {
        return new InvoiceId(UuidCreator.getTimeOrderedEpoch());
    }

    public static InvoiceId of(UUID value) {
        return new InvoiceId(value);
    }
}
