package es.ugarrio.arqui.notification.usecase;

import es.ugarrio.arqui.notification.domain.model.NotificationContent;

/**
 * Textos del push web por hito (fase 5). El body referencia el pedido por su
 * prefijo corto: en un toast/campanita el UUID completo es ruido.
 *
 * Clase pura sin Spring: formateo de datos de negocio, testeable a secas
 * (mismo criterio que OrderPaidEmailComposer).
 */
public final class OrderStatusWebComposer {

    private OrderStatusWebComposer() {
    }

    public static NotificationContent compose(ProcessOrderStatusCommand command) {
        String shortId = command.orderId().toString().substring(0, 8);
        return switch (command.milestone()) {
            case SHIPPED -> NotificationContent.of("Pedido enviado",
                    "Tu pedido " + shortId + " está en camino.");
            case DELIVERED -> NotificationContent.of("Pedido entregado",
                    "Tu pedido " + shortId + " ha sido entregado. ¡Gracias por tu compra!");
        };
    }
}
