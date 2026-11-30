package es.ugarrio.arqui.billing.domain.model;

import es.ugarrio.arqui.billing.domain.exception.InvalidInvoiceDataException;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ValueObjectsTest {

    @Nested
    class InvoiceNumberTest {

        @Test
        void formateaSerieYCorrelativoConSeisDigitos() {
            assertThat(new InvoiceNumber("F2026", 123).formatted()).isEqualTo("F2026-000123");
            assertThat(new InvoiceNumber("F2026", 1).formatted()).isEqualTo("F2026-000001");
        }

        @Test
        void noTruncaCorrelativosDeMasDeSeisDigitos() {
            assertThat(new InvoiceNumber("F2026", 1234567).formatted()).isEqualTo("F2026-1234567");
        }

        @Test
        void rechazaSerieVaciaYNumeroNoPositivo() {
            assertThatThrownBy(() -> new InvoiceNumber(" ", 1))
                    .isInstanceOf(InvalidInvoiceDataException.class);
            assertThatThrownBy(() -> new InvoiceNumber("F2026", 0))
                    .isInstanceOf(InvalidInvoiceDataException.class);
            assertThatThrownBy(() -> new InvoiceNumber("F2026", -5))
                    .isInstanceOf(InvalidInvoiceDataException.class);
        }
    }

    @Nested
    class MoneyTest {

        @Test
        void admiteCeroPeroNoNegativo() {
            assertThat(Money.of(BigDecimal.ZERO, "EUR").isPositive()).isFalse();
            assertThatThrownBy(() -> Money.of(new BigDecimal("-0.01"), "EUR"))
                    .isInstanceOf(InvalidInvoiceDataException.class);
        }

        @Test
        void rechazaMasDeDosDecimales() {
            assertThatThrownBy(() -> Money.of(new BigDecimal("1.999"), "EUR"))
                    .isInstanceOf(InvalidInvoiceDataException.class);
        }

        @Test
        void rechazaMonedaQueNoSeaDeTresLetras() {
            assertThatThrownBy(() -> Money.of(BigDecimal.ONE, "EURO"))
                    .isInstanceOf(InvalidInvoiceDataException.class);
            assertThatThrownBy(() -> Money.of(BigDecimal.ONE, null))
                    .isInstanceOf(InvalidInvoiceDataException.class);
        }
    }

    @Nested
    class InvoiceLineTest {

        @Test
        void rechazaCantidadNoPositiva() {
            assertThatThrownBy(() -> new InvoiceLine(UUID.randomUUID(), "SKU-1", "Producto", 0,
                    Money.of(BigDecimal.ONE, "EUR")))
                    .isInstanceOf(InvalidInvoiceDataException.class);
        }

        @Test
        void rechazaSkuYNombreVacios() {
            assertThatThrownBy(() -> new InvoiceLine(UUID.randomUUID(), " ", "Producto", 1,
                    Money.of(BigDecimal.ONE, "EUR")))
                    .isInstanceOf(InvalidInvoiceDataException.class);
            assertThatThrownBy(() -> new InvoiceLine(UUID.randomUUID(), "SKU-1", " ", 1,
                    Money.of(BigDecimal.ONE, "EUR")))
                    .isInstanceOf(InvalidInvoiceDataException.class);
        }
    }

    @Nested
    class DiscountSnapshotTest {

        @Test
        void rechazaValorNoPositivo() {
            assertThatThrownBy(() -> new DiscountSnapshot("VERANO10", DiscountSnapshot.Type.PERCENT,
                    BigDecimal.ZERO, Money.of(BigDecimal.ONE, "EUR")))
                    .isInstanceOf(InvalidInvoiceDataException.class);
        }
    }

    @Nested
    class InvoiceIdTest {

        @Test
        void generaUuidV7() {
            assertThat(InvoiceId.generate().value().version()).isEqualTo(7);
        }
    }
}
