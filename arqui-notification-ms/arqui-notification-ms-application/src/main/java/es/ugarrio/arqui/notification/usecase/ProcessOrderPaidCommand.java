package es.ugarrio.arqui.notification.usecase;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Comando del caso de uso ProcessOrderPaid (fase 3): los datos de negocio del evento
 * OrderPaid v1/v2 tal cual llegan del bus (event-carried state transfer: todo lo que el
 * email necesita viene aqui; NO se consulta a order-ms).
 *
 * discount (fase 4, OrderPaid v2): null si el pedido no llevo cupon (o el evento es v1).
 * total y taxBreakdown ya viajan NETOS de descuento; el bloque solo sirve para EXPLICAR
 * el total en el email ("Subtotal, cupon X −N, Total").
 *
 * Lo construye el adapter de messaging a partir del envelope Kafka. El eventId es la
 * clave de idempotencia (exactamente-un-email por pedido, modulo la ventana SMTP
 * documentada en ProcessedEventRepository).
 */
public record ProcessOrderPaidCommand(
        UUID eventId,
        UUID orderId,
        UUID userId,
        Instant paidAt,
        Amount total,
        Amount taxTotal,
        List<TaxLine> taxBreakdown,
        Discount discount,
        List<Line> lines) {

    /** Compatibilidad: evento v1 o pedido sin cupon (discount = null). */
    public ProcessOrderPaidCommand(UUID eventId, UUID orderId, UUID userId, Instant paidAt,
                                   Amount total, Amount taxTotal, List<TaxLine> taxBreakdown,
                                   List<Line> lines) {
        this(eventId, orderId, userId, paidAt, total, taxTotal, taxBreakdown, null, lines);
    }

    public ProcessOrderPaidCommand {
        if (eventId == null) throw new IllegalArgumentException("eventId es obligatorio");
        if (orderId == null) throw new IllegalArgumentException("orderId es obligatorio");
        if (userId == null) throw new IllegalArgumentException("userId es obligatorio");
        if (paidAt == null) throw new IllegalArgumentException("paidAt es obligatorio");
        if (total == null) throw new IllegalArgumentException("total es obligatorio");
        if (taxTotal == null) throw new IllegalArgumentException("taxTotal es obligatorio");
        if (taxBreakdown == null) throw new IllegalArgumentException("taxBreakdown es obligatorio");
        if (lines == null || lines.isEmpty()) throw new IllegalArgumentException("lines no puede estar vacio");
        taxBreakdown = List.copyOf(taxBreakdown);
        lines = List.copyOf(lines);
    }

    public record Amount(BigDecimal amount, String currency) {
        public Amount {
            if (amount == null || currency == null || currency.isBlank()) {
                throw new IllegalArgumentException("Importe y moneda son obligatorios");
            }
        }
    }

    public record TaxLine(BigDecimal ratePct, Amount base, Amount tax) {
        public TaxLine {
            if (ratePct == null || base == null || tax == null) {
                throw new IllegalArgumentException("Linea de IVA incompleta");
            }
        }
    }

    /** Cupon aplicado (OrderPaid v2): codigo e importe descontado — lo que el email explica. */
    public record Discount(String code, Amount amount) {
        public Discount {
            if (code == null || code.isBlank() || amount == null) {
                throw new IllegalArgumentException("Descuento incompleto");
            }
        }
    }

    /** digitalAssetRef solo en lineas DIGITAL (null en fisicas), como en el schema v1. */
    public record Line(String sku, String name, String type, int quantity,
                       Amount unitPrice, String digitalAssetRef) {
        public Line {
            if (sku == null || name == null || type == null || unitPrice == null) {
                throw new IllegalArgumentException("Linea de pedido incompleta");
            }
            if (quantity < 1) throw new IllegalArgumentException("La cantidad debe ser >= 1");
        }

        public boolean isDigital() {
            return "DIGITAL".equals(type);
        }
    }
}
