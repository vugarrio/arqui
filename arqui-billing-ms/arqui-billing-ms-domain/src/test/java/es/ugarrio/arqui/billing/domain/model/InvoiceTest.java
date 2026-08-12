package es.ugarrio.arqui.billing.domain.model;

import es.ugarrio.arqui.billing.domain.exception.InvalidInvoiceDataException;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * issue() valida coherencia mínima (design.md §3): líneas no vacías, total positivo,
 * moneda única. NO verifica la aritmética del evento (I-4) — eso se comprueba aquí
 * emitiendo con importes "incoherentes" que deben aceptarse tal cual.
 */
class InvoiceTest {

    private static final UUID ORDER_ID = UUID.randomUUID();
    private static final UUID USER_ID = UUID.randomUUID();
    private static final Instant PAID_AT = Instant.parse("2026-07-12T10:15:30Z");
    private static final Instant ISSUED_AT = Instant.parse("2026-07-12T10:15:35Z");

    private static Money eur(String amount) {
        return Money.of(new BigDecimal(amount), "EUR");
    }

    private static InvoiceLine line(String sku, String amount) {
        return new InvoiceLine(UUID.randomUUID(), sku, "Producto " + sku, 1, eur(amount));
    }

    private static SellerSnapshot seller() {
        return new SellerSnapshot("Arqui Tienda Demo S.L.", "B00000000", "Calle Falsa 123, Madrid");
    }

    private static Invoice issueValid(DiscountSnapshot discount) {
        return Invoice.issue(
                InvoiceId.generate(), new InvoiceNumber("F2026", 1), ORDER_ID, USER_ID,
                ISSUED_AT, PAID_AT, eur("121.00"), eur("21.00"),
                List.of(line("SKU-1", "100.00")),
                List.of(new TaxLine(new BigDecimal("21"), eur("100.00"), eur("21.00"))),
                discount, seller());
    }

    @Nested
    class Emision {

        @Test
        void emiteFacturaCompletaSinDescuento() {
            Invoice invoice = issueValid(null);

            assertThat(invoice.number().formatted()).isEqualTo("F2026-000001");
            assertThat(invoice.orderId()).isEqualTo(ORDER_ID);
            assertThat(invoice.userId()).isEqualTo(USER_ID);
            assertThat(invoice.issuedAt()).isEqualTo(ISSUED_AT);
            assertThat(invoice.paidAt()).isEqualTo(PAID_AT);
            assertThat(invoice.total()).isEqualTo(eur("121.00"));
            assertThat(invoice.lines()).hasSize(1);
            assertThat(invoice.taxBreakdown()).hasSize(1);
            assertThat(invoice.discount()).isEmpty();
            assertThat(invoice.seller().legalName()).isEqualTo("Arqui Tienda Demo S.L.");
        }

        @Test
        void emiteFacturaConDescuentoDeCupon() {
            var discount = new DiscountSnapshot("VERANO10", DiscountSnapshot.Type.PERCENT,
                    new BigDecimal("10"), eur("12.10"));

            Invoice invoice = issueValid(discount);

            assertThat(invoice.discount()).isPresent();
            assertThat(invoice.discount().orElseThrow().code()).isEqualTo("VERANO10");
        }

        @Test
        void noRecalculaLaAritmeticaDelEvento() {
            // I-4: total que NO cuadra con líneas ni IVA se acepta tal cual — la fuente
            // de verdad del cálculo es order-ms, billing copia literal.
            Invoice invoice = Invoice.issue(
                    InvoiceId.generate(), new InvoiceNumber("F2026", 2), ORDER_ID, USER_ID,
                    ISSUED_AT, PAID_AT, eur("999.99"), eur("0.01"),
                    List.of(line("SKU-1", "1.00")),
                    List.of(new TaxLine(new BigDecimal("21"), eur("5.00"), eur("7.77"))),
                    null, seller());

            assertThat(invoice.total()).isEqualTo(eur("999.99"));
        }

        @Test
        void lasFechasDeEmisionYPagoSonCamposDistintos() {
            Invoice invoice = issueValid(null);

            assertThat(invoice.issuedAt()).isAfter(invoice.paidAt());
        }
    }

    @Nested
    class Validaciones {

        @Test
        void rechazaFacturaSinLineas() {
            assertThatThrownBy(() -> Invoice.issue(
                    InvoiceId.generate(), new InvoiceNumber("F2026", 1), ORDER_ID, USER_ID,
                    ISSUED_AT, PAID_AT, eur("121.00"), eur("21.00"),
                    List.of(), List.of(), null, seller()))
                    .isInstanceOf(InvalidInvoiceDataException.class)
                    .hasMessageContaining("al menos una línea");
        }

        @Test
        void rechazaTotalCero() {
            assertThatThrownBy(() -> Invoice.issue(
                    InvoiceId.generate(), new InvoiceNumber("F2026", 1), ORDER_ID, USER_ID,
                    ISSUED_AT, PAID_AT, eur("0.00"), eur("0.00"),
                    List.of(line("SKU-1", "0.00")), List.of(), null, seller()))
                    .isInstanceOf(InvalidInvoiceDataException.class)
                    .hasMessageContaining("positivo");
        }

        @Test
        void rechazaMonedaMixtaEnLineas() {
            var lineaEnDolares = new InvoiceLine(UUID.randomUUID(), "SKU-USD", "Producto USD", 1,
                    Money.of(new BigDecimal("100.00"), "USD"));

            assertThatThrownBy(() -> Invoice.issue(
                    InvoiceId.generate(), new InvoiceNumber("F2026", 1), ORDER_ID, USER_ID,
                    ISSUED_AT, PAID_AT, eur("121.00"), eur("21.00"),
                    List.of(lineaEnDolares), List.of(), null, seller()))
                    .isInstanceOf(InvalidInvoiceDataException.class)
                    .hasMessageContaining("Moneda mixta");
        }

        @Test
        void rechazaMonedaMixtaEnElDesgloseDeIva() {
            var ivaEnDolares = new TaxLine(new BigDecimal("21"),
                    Money.of(new BigDecimal("100.00"), "USD"),
                    Money.of(new BigDecimal("21.00"), "USD"));

            assertThatThrownBy(() -> Invoice.issue(
                    InvoiceId.generate(), new InvoiceNumber("F2026", 1), ORDER_ID, USER_ID,
                    ISSUED_AT, PAID_AT, eur("121.00"), eur("21.00"),
                    List.of(line("SKU-1", "100.00")), List.of(ivaEnDolares), null, seller()))
                    .isInstanceOf(InvalidInvoiceDataException.class)
                    .hasMessageContaining("Moneda mixta");
        }

        @Test
        void rechazaMonedaMixtaEnElDescuento() {
            var descuentoEnDolares = new DiscountSnapshot("VERANO10", DiscountSnapshot.Type.PERCENT,
                    new BigDecimal("10"), Money.of(new BigDecimal("12.10"), "USD"));

            assertThatThrownBy(() -> issueValid(descuentoEnDolares))
                    .isInstanceOf(InvalidInvoiceDataException.class)
                    .hasMessageContaining("Moneda mixta");
        }
    }

    @Nested
    class Inmutabilidad {

        @Test
        void lasListasExpuestasSonInmutables() {
            Invoice invoice = issueValid(null);

            assertThatThrownBy(() -> invoice.lines().add(line("SKU-X", "1.00")))
                    .isInstanceOf(UnsupportedOperationException.class);
            assertThatThrownBy(() -> invoice.taxBreakdown().clear())
                    .isInstanceOf(UnsupportedOperationException.class);
        }

        @Test
        void reconstituteRehidrataSinRevalidarNegocio() {
            // La rehidratación no re-aplica reglas de emisión: lo persistido ya las pasó.
            Invoice invoice = Invoice.reconstitute(
                    InvoiceId.generate(), new InvoiceNumber("F2025", 999999), ORDER_ID, USER_ID,
                    ISSUED_AT, PAID_AT, eur("121.00"), eur("21.00"),
                    List.of(line("SKU-1", "100.00")), List.of(), null, seller());

            assertThat(invoice.number().formatted()).isEqualTo("F2025-999999");
        }
    }
}
