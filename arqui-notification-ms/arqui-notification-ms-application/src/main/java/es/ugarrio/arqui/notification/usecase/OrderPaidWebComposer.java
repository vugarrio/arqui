package es.ugarrio.arqui.notification.usecase;

import es.ugarrio.arqui.notification.domain.model.NotificationContent;

/**
 * Textos del push web de confirmacion de pago (fase 5). El body referencia el pedido
 * por su prefijo corto (mismo criterio que OrderStatusWebComposer) y ramifica por el
 * tipo de pedido: los 100 % digitales no pasan por ship/deliver (van de markPaid
 * directo a DELIVERED), asi que este es su unico push y no puede prometer un envio.
 *
 * Clase pura sin Spring: formateo de datos de negocio, testeable a secas
 * (mismo criterio que OrderPaidEmailComposer).
 */
public final class OrderPaidWebComposer {

    private OrderPaidWebComposer() {
    }

    public static NotificationContent compose(ProcessOrderPaidCommand command) {
        String shortId = command.orderId().toString().substring(0, 8);
        boolean allDigital = command.lines().stream()
                .allMatch(ProcessOrderPaidCommand.Line::isDigital);
        String body = allDigital
                ? "Tu pedido " + shortId + " está pagado. Ya puedes descargar tus productos."
                : "Tu pedido " + shortId + " está pagado. Te avisaremos cuando salga.";
        return NotificationContent.of("Pedido confirmado", body);
    }
}
