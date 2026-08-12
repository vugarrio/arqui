package es.ugarrio.arqui.order.domain.order;

import es.ugarrio.arqui.order.domain.exception.InvalidOrderDataException;
import es.ugarrio.arqui.order.domain.shared.Money;

import java.math.BigDecimal;
import java.util.Set;

/**
 * Snapshot del descuento aplicado al pedido (I-23): código, tipo, valor nominal e importe
 * descontado, congelados en el checkout. Desactivar o agotar el cupón después no toca esto.
 * Tipos PLANOS deliberadamente — NO referencia DiscountType ni nada del módulo promotion:
 * la frontera I-25 prohíbe que domain.order dependa de domain.promotion. Lo construye el
 * caso de uso de checkout desde el resultado del port de canje.
 */
public record AppliedDiscount(String code, String type, BigDecimal value, Money amount) {

    private static final Set<String> TYPES = Set.of("PERCENT", "FIXED_AMOUNT");

    public AppliedDiscount {
        if (code == null || code.isBlank()) {
            throw new InvalidOrderDataException("El descuento requiere código de cupón");
        }
        if (type == null || !TYPES.contains(type)) {
            throw new InvalidOrderDataException("Tipo de descuento inválido: " + type);
        }
        if (value == null || value.signum() <= 0) {
            throw new InvalidOrderDataException("El valor nominal del descuento debe ser > 0");
        }
        if (amount == null || !amount.isPositive()) {
            throw new InvalidOrderDataException("El importe descontado debe ser > 0");
        }
    }
}
