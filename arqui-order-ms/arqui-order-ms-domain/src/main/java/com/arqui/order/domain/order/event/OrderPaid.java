package com.arqui.order.domain.order.event;

import com.arqui.order.domain.order.TaxBreakdown;
import com.arqui.order.domain.shared.Money;
import com.arqui.order.domain.shared.OrderId;
import com.arqui.order.domain.shared.ProductType;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * El pedido quedó pagado. Event-carried state transfer: líneas COMPLETAS como snapshot
 * (con digitalAssetRef en las digitales) para que notification-ms entregue sin preguntar
 * a nadie. Lleva userId, NUNCA email (decisión 7 del diseño: sin PII en el bus).
 * Contrato: contracts/order-paid.v1.schema.json.
 */
public record OrderPaid(OrderId orderId, UUID userId, Instant paidAt, Money total,
                        Money taxTotal, TaxBreakdown taxBreakdown,
                        List<Line> lines) implements OrderEvent {

    public record Line(UUID productId, String sku, String name, ProductType type, int quantity,
                       Money unitPrice, String digitalAssetRef) {
    }

    public OrderPaid {
        lines = List.copyOf(lines);
    }
}
