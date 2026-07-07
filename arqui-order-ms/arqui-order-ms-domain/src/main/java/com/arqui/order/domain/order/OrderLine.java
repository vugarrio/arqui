package com.arqui.order.domain.order;

import com.arqui.order.domain.exception.InvalidOrderDataException;
import com.arqui.order.domain.shared.Money;
import com.arqui.order.domain.shared.ProductType;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Línea de pedido: SNAPSHOT tomado de la réplica en el instante del checkout (I-2).
 * Inmutable desde entonces — ningún PriceChanged posterior la toca. El % de IVA también
 * se congela (si Hacienda cambia el IVA mañana, este pedido conserva el suyo).
 * Precio unitario = PVP con IVA incluido (A-2).
 */
public record OrderLine(UUID productId, String sku, String name, ProductType type, int quantity,
                        Money unitPrice, String taxRateId, BigDecimal taxRatePct,
                        String digitalAssetRef) {

    public OrderLine {
        if (productId == null) {
            throw new InvalidOrderDataException("La línea requiere productId");
        }
        if (sku == null || sku.isBlank() || name == null || name.isBlank()) {
            throw new InvalidOrderDataException("La línea requiere sku y nombre (snapshot)");
        }
        if (type == null) {
            throw new InvalidOrderDataException("La línea requiere tipo de producto");
        }
        if (quantity < 1) {
            throw new InvalidOrderDataException("La cantidad debe ser entera >= 1 (I-1): " + quantity);
        }
        if (unitPrice == null || !unitPrice.isPositive()) {
            throw new InvalidOrderDataException("El precio unitario debe ser mayor que cero");
        }
        if (taxRateId == null || taxRateId.isBlank() || taxRatePct == null || taxRatePct.signum() < 0) {
            throw new InvalidOrderDataException("La línea requiere tipo de IVA (id y % >= 0)");
        }
        if (type == ProductType.DIGITAL && (digitalAssetRef == null || digitalAssetRef.isBlank())) {
            throw new InvalidOrderDataException("Una línea digital requiere digitalAssetRef");
        }
        if (type == ProductType.PHYSICAL && digitalAssetRef != null) {
            throw new InvalidOrderDataException("Una línea física no lleva digitalAssetRef");
        }
    }

    public Money lineTotal() {
        return unitPrice.multiply(quantity);
    }

    public boolean isPhysical() {
        return type == ProductType.PHYSICAL;
    }
}
