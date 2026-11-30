package es.ugarrio.arqui.order.application.cart.result;

import es.ugarrio.arqui.order.domain.shared.Money;

import java.util.List;
import java.util.UUID;

/**
 * Proyección del carrito: líneas × precio VIVO de la réplica (UC-02). Las líneas con
 * purchasable = false se muestran señalizadas ("ya no disponible") y no suman al total
 * — validación perezosa, nunca purga silenciosa (flujo 2e del análisis).
 */
public record CartView(String cartId, List<Line> lines, Money total, Coupon coupon) {

    public record Line(UUID productId, String sku, String name, int quantity,
                       Money unitPrice, Money lineTotal, String mainImageUrl,
                       boolean purchasable) {
    }

    /**
     * Estimación VIVA del cupón anotado (fase 4): se revalida en cada proyección
     * (validación perezosa). Si dejó de valer: applicable=false + motivo, la anotación
     * NO se borra en silencio. null = carrito sin cupón.
     */
    public record Coupon(String code, boolean applicable, String reasonCode, String message,
                         Money minimumRequired, Money discountAmount, Money totalAfterDiscount) {
    }
}
