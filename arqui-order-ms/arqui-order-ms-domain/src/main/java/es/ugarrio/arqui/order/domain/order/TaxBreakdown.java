package es.ugarrio.arqui.order.domain.order;

import es.ugarrio.arqui.order.domain.exception.InvalidOrderDataException;
import es.ugarrio.arqui.order.domain.shared.Money;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;

/**
 * Desglose de IVA calculado hacia atrás desde el PVP (I-3, A-2):
 * base = importe / (1 + %/100), cuota = importe − base, agrupado por tipo.
 * Se calcula al crear el pedido y es inmutable después (deriva de líneas snapshot).
 * Desde fase 4 el importe de entrada es el NETO de descuento de cada línea (I-23):
 * el descuento comercial minora la base imponible. Sin cupón, neto = bruto y el
 * resultado es idéntico al de fase 2.
 */
public record TaxBreakdown(List<TaxLine> lines) {

    public record TaxLine(BigDecimal ratePct, Money base, Money tax) {
        public TaxLine {
            if (ratePct == null || ratePct.signum() < 0) {
                throw new InvalidOrderDataException("El % de IVA del desglose debe ser >= 0");
            }
        }
    }

    public TaxBreakdown {
        lines = List.copyOf(lines);
    }

    static TaxBreakdown fromLines(List<OrderLine> orderLines) {
        var totalsByRate = new LinkedHashMap<BigDecimal, Money>();
        for (var line : orderLines) {
            totalsByRate.merge(line.taxRatePct().stripTrailingZeros(), line.netTotal(), Money::plus);
        }
        var taxLines = new ArrayList<TaxLine>();
        totalsByRate.forEach((ratePct, gross) -> {
            var divisor = BigDecimal.ONE.add(ratePct.movePointLeft(2));
            var baseAmount = gross.amount().divide(divisor, 2, RoundingMode.HALF_UP);
            var base = Money.of(baseAmount, gross.currency());
            taxLines.add(new TaxLine(ratePct, base, gross.minus(base)));
        });
        return new TaxBreakdown(taxLines);
    }

    public Money totalTax(String currency) {
        return lines.stream().map(TaxLine::tax).reduce(Money.zero(currency), Money::plus);
    }
}
