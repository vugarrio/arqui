package es.ugarrio.arqui.order.domain.order;

import es.ugarrio.arqui.order.domain.exception.InvalidOrderDataException;
import es.ugarrio.arqui.order.domain.shared.Money;
import es.ugarrio.arqui.order.domain.shared.ProductType;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Línea de pedido: SNAPSHOT tomado de la réplica en el instante del checkout (I-2).
 * Inmutable desde entonces — ningún PriceChanged posterior la toca. El % de IVA también
 * se congela (si Hacienda cambia el IVA mañana, este pedido conserva el suyo).
 * Precio unitario = PVP con IVA incluido (A-2).
 * {@code lineDiscount} es la parte del descuento del cupón prorrateada a esta línea
 * (I-23, fase 4): CERO sin cupón; el desglose de IVA se calcula desde {@link #netTotal()}.
 */
public record OrderLine(UUID productId, String sku, String name, ProductType type, int quantity,
                        Money unitPrice, String taxRateId, BigDecimal taxRatePct,
                        String digitalAssetRef, Money lineDiscount) {

    /** Línea sin descuento (pre-cupones y líneas de pedidos sin cupón). */
    public OrderLine(UUID productId, String sku, String name, ProductType type, int quantity,
                     Money unitPrice, String taxRateId, BigDecimal taxRatePct,
                     String digitalAssetRef) {
        this(productId, sku, name, type, quantity, unitPrice, taxRateId, taxRatePct,
                digitalAssetRef, unitPrice == null ? null : Money.zero(unitPrice.currency()));
    }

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
        if (lineDiscount == null) {
            throw new InvalidOrderDataException("La línea requiere descuento (CERO si no hay cupón)");
        }
        if (lineDiscount.amount().compareTo(unitPrice.multiply(quantity).amount()) > 0) {
            throw new InvalidOrderDataException(
                    "El descuento de línea no puede superar su importe: " + lineDiscount.amount());
        }
    }

    public Money lineTotal() {
        return unitPrice.multiply(quantity);
    }

    /** Importe neto de descuento: lo que alimenta el desglose de IVA y los totales (I-23). */
    public Money netTotal() {
        return lineTotal().minus(lineDiscount);
    }

    /** Copia con la parte prorrateada del descuento del cupón (la llama solo Order.checkout). */
    OrderLine withDiscount(Money discount) {
        return new OrderLine(productId, sku, name, type, quantity, unitPrice, taxRateId,
                taxRatePct, digitalAssetRef, discount);
    }

    public boolean isPhysical() {
        return type == ProductType.PHYSICAL;
    }
}
