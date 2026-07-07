package com.arqui.order.application.cart.result;

import com.arqui.order.domain.shared.Money;

import java.util.List;
import java.util.UUID;

/**
 * Proyección del carrito: líneas × precio VIVO de la réplica (UC-02). Las líneas con
 * purchasable = false se muestran señalizadas ("ya no disponible") y no suman al total
 * — validación perezosa, nunca purga silenciosa (flujo 2e del análisis).
 */
public record CartView(String cartId, List<Line> lines, Money total) {

    public record Line(UUID productId, String sku, String name, int quantity,
                       Money unitPrice, Money lineTotal, String mainImageUrl,
                       boolean purchasable) {
    }
}
