package es.ugarrio.arqui.notification.usecase;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class OrderPaidEmailComposerTest {

    private static ProcessOrderPaidCommand.Amount eur(String value) {
        return new ProcessOrderPaidCommand.Amount(new BigDecimal(value), "EUR");
    }

    private static ProcessOrderPaidCommand order(List<ProcessOrderPaidCommand.Line> lines) {
        return new ProcessOrderPaidCommand(
                UUID.randomUUID(),
                UUID.fromString("019f3fc8-864f-70f7-9cb6-3dd521184bc6"),
                UUID.randomUUID(),
                Instant.parse("2026-07-08T10:30:00Z"),
                eur("159.80"), eur("27.74"),
                List.of(new ProcessOrderPaidCommand.TaxLine(new BigDecimal("21"), eur("132.06"), eur("27.74"))),
                lines);
    }

    @Test
    @DisplayName("el email lleva pedido, líneas, desglose de IVA y total")
    void composesConfirmationEmail() {
        var content = OrderPaidEmailComposer.compose(order(List.of(
                new ProcessOrderPaidCommand.Line("KB-MECH-001", "Teclado mecánico", "PHYSICAL", 2, eur("79.90"), null))));

        assertThat(content.subject()).isEqualTo("Confirmación de tu pedido 019f3fc8");
        assertThat(content.body())
                .contains("019f3fc8-864f-70f7-9cb6-3dd521184bc6")
                .contains("Teclado mecánico x2")
                .contains("21% — cuota")
                .contains("TOTAL (IVA incluido): 159,80 €");
    }

    @Test
    @DisplayName("con cupón (v2): Subtotal + línea del cupón antes del TOTAL neto; sin cupón, nada")
    void couponLineOnlyWhenDiscountPresent() {
        var withoutCoupon = OrderPaidEmailComposer.compose(order(List.of(
                new ProcessOrderPaidCommand.Line("KB-1", "Teclado", "PHYSICAL", 1, eur("79.90"), null))));
        assertThat(withoutCoupon.body()).doesNotContain("Cupón").doesNotContain("Subtotal");

        var discounted = new ProcessOrderPaidCommand(
                UUID.randomUUID(),
                UUID.fromString("019f3fc8-864f-70f7-9cb6-3dd521184bc6"),
                UUID.randomUUID(),
                Instant.parse("2026-07-12T10:30:00Z"),
                eur("143.82"), eur("24.96"),
                List.of(new ProcessOrderPaidCommand.TaxLine(new BigDecimal("21"), eur("118.86"), eur("24.96"))),
                new ProcessOrderPaidCommand.Discount("VERANO10", eur("15.98")),
                List.of(new ProcessOrderPaidCommand.Line("KB-MECH-001", "Teclado mecánico", "PHYSICAL", 2,
                        eur("79.90"), null)));
        var withCoupon = OrderPaidEmailComposer.compose(discounted);

        assertThat(withCoupon.body())
                .contains("Subtotal: 159,80 €")
                .contains("Cupón VERANO10: -15,98 €")
                .contains("TOTAL (IVA incluido): 143,82 €");
    }

    @Test
    @DisplayName("la sección Tus descargas solo aparece con líneas digitales, con su digitalAssetRef")
    void digitalSectionOnlyForDigitalLines() {
        var physical = OrderPaidEmailComposer.compose(order(List.of(
                new ProcessOrderPaidCommand.Line("KB-1", "Teclado", "PHYSICAL", 1, eur("79.90"), null))));
        assertThat(physical.body()).doesNotContain("Tus descargas");

        var mixed = OrderPaidEmailComposer.compose(order(List.of(
                new ProcessOrderPaidCommand.Line("KB-1", "Teclado", "PHYSICAL", 1, eur("79.90"), null),
                new ProcessOrderPaidCommand.Line("EB-1", "Ebook Kafka", "DIGITAL", 1, eur("9.90"),
                        "https://cdn.arqui.local/assets/ebook-kafka.pdf"))));
        assertThat(mixed.body())
                .contains("Tus descargas")
                .contains("Ebook Kafka: https://cdn.arqui.local/assets/ebook-kafka.pdf")
                .doesNotContain("Teclado: ");
    }
}
