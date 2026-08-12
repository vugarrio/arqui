package es.ugarrio.arqui.order.domain.order;

import es.ugarrio.arqui.order.domain.shared.Money;
import es.ugarrio.arqui.order.domain.shared.ProductType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Desglose de IVA hacia atrás desde el PVP (I-3, A-2), agrupado por tipo. */
class TaxBreakdownTest {

    private static Money eur(String amount) {
        return Money.of(new BigDecimal(amount), "EUR");
    }

    private static OrderLine line(String unitPrice, int qty, String ratePct, ProductType type, String assetRef) {
        return new OrderLine(UUID.randomUUID(), "SKU", "Producto", type, qty,
                eur(unitPrice), "IVA-" + ratePct, new BigDecimal(ratePct), assetRef);
    }

    @Test
    @DisplayName("desglose de una línea al 21 %: base = gross / 1.21, cuota = resto")
    void singleRate() {
        var breakdown = TaxBreakdown.fromLines(List.of(line("121.00", 1, "21", ProductType.PHYSICAL, null)));

        assertThat(breakdown.lines()).hasSize(1);
        var taxLine = breakdown.lines().getFirst();
        assertThat(taxLine.base().amount()).isEqualByComparingTo("100.00");
        assertThat(taxLine.tax().amount()).isEqualByComparingTo("21.00");
    }

    @Test
    @DisplayName("dos tipos de IVA distintos producen dos líneas de desglose separadas")
    void twoDistinctRatesProduceTwoLines() {
        var breakdown = TaxBreakdown.fromLines(List.of(
                line("121.00", 1, "21", ProductType.PHYSICAL, null),
                line("110.00", 1, "10", ProductType.PHYSICAL, null)));

        assertThat(breakdown.lines()).hasSize(2);
        assertThat(breakdown.totalTax("EUR").amount()).isEqualByComparingTo("31.00"); // 21 + 10
    }

    @Test
    @DisplayName("líneas del mismo tipo se agrupan y suman el bruto antes de repartir")
    void sameRateGroupsGross() {
        var breakdown = TaxBreakdown.fromLines(List.of(
                line("121.00", 1, "21", ProductType.PHYSICAL, null),
                line("121.00", 1, "21", ProductType.PHYSICAL, null)));

        assertThat(breakdown.lines()).hasSize(1);
        // gross agregado 242.00 → base 200.00, cuota 42.00
        assertThat(breakdown.lines().getFirst().base().amount()).isEqualByComparingTo("200.00");
        assertThat(breakdown.lines().getFirst().tax().amount()).isEqualByComparingTo("42.00");
    }

    @Test
    @DisplayName("IVA al 0 %: base = gross, cuota = 0 (Money admite cero)")
    void zeroRate() {
        var breakdown = TaxBreakdown.fromLines(List.of(line("50.00", 1, "0", ProductType.PHYSICAL, null)));

        var taxLine = breakdown.lines().getFirst();
        assertThat(taxLine.base().amount()).isEqualByComparingTo("50.00");
        assertThat(taxLine.tax().amount()).isEqualByComparingTo("0.00");
    }
}
