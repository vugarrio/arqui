package es.ugarrio.arqui.order.domain.promotion;

import es.ugarrio.arqui.order.domain.exception.InvalidCouponDataException;
import es.ugarrio.arqui.order.domain.shared.Money;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Tipo de descuento del cupón (I-21). Sealed porque los dos tipos llevan datos distintos
 * y el cálculo se resuelve con switch exhaustivo — el caso exacto para el que sealed existe.
 * Los límites (Percent 1-90, Fixed &gt; 0 con mínimo de compra &gt; valor) garantizan por
 * construcción que el descuento nunca alcanza el total: no existen pedidos a 0 €.
 */
public sealed interface DiscountType permits DiscountType.Percent, DiscountType.FixedAmount {

    /** Importe a descontar para un total bruto dado. Siempre &lt; grossTotal (I-21). */
    Money discountFor(Money grossTotal);

    /** Etiqueta plana del tipo para snapshots y contratos: PERCENT | FIXED_AMOUNT. */
    String label();

    record Percent(int pct) implements DiscountType {
        public Percent {
            if (pct < 1 || pct > 90) {
                throw new InvalidCouponDataException(
                        "El porcentaje de descuento debe estar entre 1 y 90 (I-21): " + pct);
            }
        }

        @Override
        public Money discountFor(Money grossTotal) {
            var amount = grossTotal.amount()
                    .multiply(BigDecimal.valueOf(pct))
                    .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
            return Money.of(amount, grossTotal.currency());
        }

        @Override
        public String label() {
            return "PERCENT";
        }
    }

    record FixedAmount(Money value) implements DiscountType {
        public FixedAmount {
            if (value == null || !value.isPositive()) {
                throw new InvalidCouponDataException("El descuento fijo debe ser mayor que cero");
            }
        }

        @Override
        public Money discountFor(Money grossTotal) {
            return value;
        }

        @Override
        public String label() {
            return "FIXED_AMOUNT";
        }
    }
}
