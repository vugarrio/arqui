package es.ugarrio.arqui.billing.application.port.out;

import es.ugarrio.arqui.billing.domain.model.SellerSnapshot;

/**
 * Datos del emisor vigentes (F4B-A5: configuración del micro, prefijo billing.seller).
 * Se CONGELAN en cada factura al emitir: si la config cambia, las emitidas no (I-3).
 */
public interface SellerInfoProvider {

    SellerSnapshot current();
}
