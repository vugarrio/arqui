package es.ugarrio.arqui.notification.output;

import es.ugarrio.arqui.notification.domain.model.RecipientContact;
import es.ugarrio.arqui.notification.domain.model.UserId;

import java.util.Optional;

/**
 * Puerto de salida: resolucion de la identidad de contacto de un usuario (fase 3).
 *
 * OrderPaid viaja SIN email (decision 7 del diseno de order-ms: sin PII en el bus);
 * este puerto resuelve userId → email FUERA del camino critico de compra.
 *
 * El adapter actual (messaging) llama por REST a user-ms con una cuenta de servicio
 * interina; cuando llegue OAuth2 (fase 5) se sustituye por client-credentials sin
 * tocar este contrato. Optional.empty() = usuario inexistente (no-entregable
 * definitivo), NUNCA un fallo transitorio (eso es excepcion y se reintenta).
 */
public interface UserDirectory {

    Optional<RecipientContact> emailOf(UserId userId);
}
