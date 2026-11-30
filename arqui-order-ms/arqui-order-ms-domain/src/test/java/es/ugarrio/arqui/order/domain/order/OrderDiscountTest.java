package es.ugarrio.arqui.order.domain.order;

import es.ugarrio.arqui.order.domain.exception.InvalidOrderDataException;
import es.ugarrio.arqui.order.domain.fixture.OrderFixture;
import es.ugarrio.arqui.order.domain.order.event.OrderPaid;
import es.ugarrio.arqui.order.domain.shared.OrderId;
import es.ugarrio.arqui.order.domain.shared.ProductType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static es.ugarrio.arqui.order.domain.fixture.OrderFixture.NOW;
import static es.ugarrio.arqui.order.domain.fixture.OrderFixture.PAYMENT_WINDOW;
import static es.ugarrio.arqui.order.domain.fixture.OrderFixture.USER_ID;
import static es.ugarrio.arqui.order.domain.fixture.OrderFixture.address;
import static es.ugarrio.arqui.order.domain.fixture.OrderFixture.eur;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("Order con cupón (fase 4) — prorrateo I-23 y totales netos")
class OrderDiscountTest {

    /** Línea física de importe y % de IVA a medida (PVP con IVA incluido, A-2). */
    private static OrderLine line(String unitPrice, int qty, String taxPct) {
        return new OrderLine(UUID.randomUUID(), "SKU-" + unitPrice, "Producto " + unitPrice,
                ProductType.PHYSICAL, qty, eur(unitPrice), "IVA_" + taxPct,
                new BigDecimal(taxPct), null);
    }

    private static AppliedDiscount percent10Of(String amount) {
        return new AppliedDiscount("VERANO10", "PERCENT", new BigDecimal("10"), eur(amount));
    }

    @Nested
    @DisplayName("prorrateo entre líneas — proporcional, resto a la mayor, Σ = descuento SIEMPRE")
    class Allocation {

        @Test
        @DisplayName("ejemplo del análisis §2d: 90 € al 21 % + 10 € al 10 %, cupón 10 %")
        void analysisExample() {
            var lines = List.of(line("90.00", 1, "21"), line("10.00", 1, "10"));

            var order = Order.checkout(OrderId.newId(), USER_ID, lines, address(), "idem",
                    NOW, PAYMENT_WINDOW, percent10Of("10.00"));

            assertThat(order.grossTotal()).isEqualTo(eur("100.00"));
            assertThat(order.total()).isEqualTo(eur("90.00"));
            // la mayor (90 €) absorbe el resto: 10.00 − 1.00 = 9.00; la de 10 € recibe 1.00
            assertThat(order.lines().get(0).lineDiscount()).isEqualTo(eur("9.00"));
            assertThat(order.lines().get(1).lineDiscount()).isEqualTo(eur("1.00"));
            assertThat(order.lines().get(0).netTotal()).isEqualTo(eur("81.00"));
            assertThat(order.lines().get(1).netTotal()).isEqualTo(eur("9.00"));
        }

        @Test
        @DisplayName("el desglose de IVA se calcula desde los NETOS (81 y 9), no desde 90 y 10")
        void taxFromNetAmounts() {
            var lines = List.of(line("90.00", 1, "21"), line("10.00", 1, "10"));

            var order = Order.checkout(OrderId.newId(), USER_ID, lines, address(), "idem",
                    NOW, PAYMENT_WINDOW, percent10Of("10.00"));

            // 81.00 al 21 %: base 66.94, cuota 14.06 · 9.00 al 10 %: base 8.18, cuota 0.82
            // (el % agrupa con stripTrailingZeros, de ahí el expected igual)
            assertThat(order.taxBreakdown().lines()).containsExactly(
                    new TaxBreakdown.TaxLine(new BigDecimal("21").stripTrailingZeros(), eur("66.94"), eur("14.06")),
                    new TaxBreakdown.TaxLine(new BigDecimal("10").stripTrailingZeros(), eur("8.18"), eur("0.82")));
            assertThat(order.taxTotal()).isEqualTo(eur("14.88"));
        }

        @Test
        @DisplayName("tres líneas iguales: las no-mayores redondean HACIA ABAJO y la primera absorbe el resto")
        void equalLinesRemainderToFirst() {
            var lines = List.of(line("10.00", 1, "21"), line("10.00", 1, "21"), line("10.00", 1, "21"));
            var discount = new AppliedDiscount("CENT", "FIXED_AMOUNT", new BigDecimal("0.10"), eur("0.10"));

            var order = Order.checkout(OrderId.newId(), USER_ID, lines, address(), "idem",
                    NOW, PAYMENT_WINDOW, discount);

            // 0.10 × 10/30 = 0.0333… → DOWN 0.03 para las líneas 2 y 3; la primera: 0.04
            assertThat(order.lines().get(0).lineDiscount()).isEqualTo(eur("0.04"));
            assertThat(order.lines().get(1).lineDiscount()).isEqualTo(eur("0.03"));
            assertThat(order.lines().get(2).lineDiscount()).isEqualTo(eur("0.03"));
            assertThat(order.total()).isEqualTo(eur("29.90"));
        }

        @Test
        @DisplayName("un solo céntimo con dos líneas iguales: todo el resto a la primera, cero a la otra")
        void singleCent() {
            var lines = List.of(line("5.00", 1, "21"), line("5.00", 1, "21"));
            var discount = new AppliedDiscount("CENT", "FIXED_AMOUNT", new BigDecimal("0.01"), eur("0.01"));

            var order = Order.checkout(OrderId.newId(), USER_ID, lines, address(), "idem",
                    NOW, PAYMENT_WINDOW, discount);

            assertThat(order.lines().get(0).lineDiscount()).isEqualTo(eur("0.01"));
            assertThat(order.lines().get(1).lineDiscount()).isEqualTo(eur("0.00"));
            assertThat(order.total()).isEqualTo(eur("9.99"));
        }

        @Test
        @DisplayName("muchas líneas desiguales: la suma de descuentos de línea cuadra exacta por construcción")
        void sumAlwaysMatches() {
            var lines = List.of(line("33.33", 1, "21"), line("7.77", 3, "10"),
                    line("0.99", 7, "4"), line("129.49", 1, "21"));
            var discount = new AppliedDiscount("RARO", "PERCENT", new BigDecimal("17"), eur("32.53"));

            var order = Order.checkout(OrderId.newId(), USER_ID, lines, address(), "idem",
                    NOW, PAYMENT_WINDOW, discount);

            var allocated = order.lines().stream()
                    .map(l -> l.lineDiscount().amount())
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            assertThat(allocated).isEqualByComparingTo(new BigDecimal("32.53"));
            assertThat(order.total()).isEqualTo(order.grossTotal().minus(eur("32.53")));
        }

        @Test
        @DisplayName("un descuento que alcanza el total revienta (I-21 lo impide aguas arriba; esto es el cinturón)")
        void discountReachingTotalThrows() {
            var lines = List.of(line("10.00", 1, "21"));
            var discount = new AppliedDiscount("TODO", "FIXED_AMOUNT", new BigDecimal("10.00"), eur("10.00"));

            assertThatThrownBy(() -> Order.checkout(OrderId.newId(), USER_ID, lines, address(),
                    "idem", NOW, PAYMENT_WINDOW, discount))
                    .isInstanceOf(InvalidOrderDataException.class)
                    .hasMessageContaining("I-21");
        }
    }

    @Nested
    @DisplayName("snapshot y evento")
    class SnapshotAndEvent {

        @Test
        @DisplayName("sin cupón nada cambia: discount null, grossTotal = total (regresión fase 2)")
        void withoutCouponIdentical() {
            var order = OrderFixture.pendingPhysicalOrder();

            assertThat(order.discount()).isNull();
            assertThat(order.grossTotal()).isEqualTo(order.total());
            assertThat(order.lines().getFirst().lineDiscount().amount())
                    .isEqualByComparingTo(BigDecimal.ZERO);
        }

        @Test
        @DisplayName("OrderPaid lleva el bloque discount y el total NETO (contrato v2)")
        void orderPaidCarriesDiscount() {
            var lines = List.of(line("90.00", 1, "21"), line("10.00", 1, "10"));
            var order = Order.checkout(OrderId.newId(), USER_ID, lines, address(), "idem",
                    NOW, PAYMENT_WINDOW, percent10Of("10.00"));

            order.markPaid(NOW.plusSeconds(60));
            var event = (OrderPaid) order.pullDomainEvents().getFirst();

            assertThat(event.total()).isEqualTo(eur("90.00"));
            assertThat(event.discount()).isEqualTo(new OrderPaid.Discount("VERANO10", "PERCENT",
                    new BigDecimal("10"), eur("10.00")));
        }

        @Test
        @DisplayName("sin cupón el evento lleva discount null (v2 sin bloque, indistinguible del actual)")
        void orderPaidWithoutDiscount() {
            var order = OrderFixture.pendingPhysicalOrder();

            order.markPaid(NOW.plusSeconds(60));
            var event = (OrderPaid) order.pullDomainEvents().getFirst();

            assertThat(event.discount()).isNull();
        }

        @Test
        @DisplayName("reconstitute exige que las líneas cuadren con el snapshot (integridad I-23)")
        void reconstituteChecksIntegrity() {
            var lines = List.of(line("50.00", 1, "21")); // sin lineDiscount asignado
            var discount = percent10Of("5.00");

            assertThatThrownBy(() -> Order.reconstitute(OrderId.newId(), USER_ID, lines, address(),
                    "idem", NOW, discount, new OrderStatus.Paid(NOW), 1L))
                    .isInstanceOf(InvalidOrderDataException.class)
                    .hasMessageContaining("I-23");
        }
    }
}
