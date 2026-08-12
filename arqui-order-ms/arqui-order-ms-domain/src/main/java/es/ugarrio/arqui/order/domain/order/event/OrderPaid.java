package es.ugarrio.arqui.order.domain.order.event;

import es.ugarrio.arqui.order.domain.order.TaxBreakdown;
import es.ugarrio.arqui.order.domain.shared.Money;
import es.ugarrio.arqui.order.domain.shared.OrderId;
import es.ugarrio.arqui.order.domain.shared.ProductType;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * El pedido quedó pagado. Event-carried state transfer: líneas COMPLETAS como snapshot
 * (con digitalAssetRef en las digitales) para que notification-ms entregue sin preguntar
 * a nadie. Lleva userId, NUNCA email (decisión 7 del diseño: sin PII en el bus).
 * {@code discount} (fase 4, D-F4-1): null si el pedido no llevó cupón; si viene, el email
 * explica el total ("Subtotal, cupón X −N €, Total") sin preguntar a nadie.
 * {@code total} y {@code taxBreakdown} viajan NETOS de descuento (I-23).
 * Contrato: contracts/order-paid.v2.schema.json (v1 = historia publicada, sin discount).
 */
public record OrderPaid(OrderId orderId, UUID userId, Instant paidAt, Money total,
                        Money taxTotal, TaxBreakdown taxBreakdown, Discount discount,
                        List<Line> lines) implements OrderEvent {

    public record Line(UUID productId, String sku, String name, ProductType type, int quantity,
                       Money unitPrice, String digitalAssetRef) {
    }

    /** Snapshot plano del cupón aplicado (type: PERCENT | FIXED_AMOUNT). */
    public record Discount(String code, String type, BigDecimal value, Money amount) {
    }

    public OrderPaid {
        lines = List.copyOf(lines);
    }
}
