package es.ugarrio.arqui.notification.usecase;

import es.ugarrio.arqui.notification.domain.model.NotificationContent;

import java.math.BigDecimal;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * Composicion del email de confirmacion de compra (fase 3, analysis §3):
 * texto plano en castellano, todo el contenido sale del comando (cero llamadas a
 * order-ms). La seccion "Tus descargas" solo aparece si hay lineas digitales
 * (analysis §4: entregar = enlace del digitalAssetRef; URLs firmadas son fase 4).
 *
 * Clase pura sin Spring: es formateo de datos de negocio, testeable a secas
 * (design-fase3 D-F3-4).
 */
public final class OrderPaidEmailComposer {

    private static final DateTimeFormatter FECHA =
            DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm").withZone(ZoneId.of("Europe/Madrid"));

    private OrderPaidEmailComposer() {
    }

    public static NotificationContent compose(ProcessOrderPaidCommand order) {
        String shortId = order.orderId().toString().substring(0, 8);
        String subject = "Confirmación de tu pedido " + shortId;

        var body = new StringBuilder();
        body.append("¡Gracias por tu compra!\n\n");
        body.append("Pedido ").append(order.orderId()).append('\n');
        body.append("Pagado el ").append(FECHA.format(order.paidAt())).append("\n\n");

        body.append("Artículos:\n");
        for (var line : order.lines()) {
            body.append("  - ").append(line.name())
                    .append(" x").append(line.quantity())
                    .append(" — ").append(money(line.unitPrice())).append('\n');
        }

        body.append("\nDesglose de IVA:\n");
        for (var tax : order.taxBreakdown()) {
            body.append("  Base ").append(money(tax.base()))
                    .append(" al ").append(tax.ratePct().stripTrailingZeros().toPlainString())
                    .append("% — cuota ").append(money(tax.tax())).append('\n');
        }
        body.append("  IVA total: ").append(money(order.taxTotal())).append('\n');

        if (order.discount() != null) {
            // Fase 4 (OrderPaid v2): el total ya viene NETO; el subtotal se reconstruye
            // sumando el descuento — el email explica el precio, no lo recalcula.
            var subtotal = new ProcessOrderPaidCommand.Amount(
                    order.total().amount().add(order.discount().amount().amount()),
                    order.total().currency());
            body.append("\nSubtotal: ").append(money(subtotal)).append('\n');
            body.append("Cupón ").append(order.discount().code()).append(": -")
                    .append(money(order.discount().amount())).append('\n');
        }
        body.append("\nTOTAL (IVA incluido): ").append(money(order.total())).append('\n');

        var digitals = order.lines().stream().filter(ProcessOrderPaidCommand.Line::isDigital).toList();
        if (!digitals.isEmpty()) {
            body.append("\nTus descargas:\n");
            for (var line : digitals) {
                body.append("  - ").append(line.name()).append(": ")
                        .append(line.digitalAssetRef()).append('\n');
            }
        }

        body.append("\n— La tienda Arqui\n");
        return new NotificationContent(subject, body.toString());
    }

    private static String money(ProcessOrderPaidCommand.Amount amount) {
        return format(amount.amount()) + " " + symbol(amount.currency());
    }

    private static String format(BigDecimal value) {
        return String.format(Locale.forLanguageTag("es-ES"), "%,.2f", value);
    }

    private static String symbol(String currency) {
        return "EUR".equals(currency) ? "€" : currency;
    }
}
