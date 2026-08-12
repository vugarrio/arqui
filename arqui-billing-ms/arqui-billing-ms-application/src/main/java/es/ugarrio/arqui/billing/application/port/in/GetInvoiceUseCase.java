package es.ugarrio.arqui.billing.application.port.in;

import es.ugarrio.arqui.billing.domain.model.Invoice;
import es.ugarrio.arqui.billing.domain.model.InvoiceId;

import java.util.UUID;

/**
 * Consulta de una factura (dueño o gestor). Lanza InvoiceNotFoundException tanto si no
 * existe como si el requester no puede verla (mismo 404: no se filtra existencia).
 * byOrderId con 404 también cubre el "generándose": la web reintenta (analysis §8).
 */
public interface GetInvoiceUseCase {

    Invoice byId(InvoiceId id, Requester requester);

    Invoice byOrderId(UUID orderId, Requester requester);
}
