package es.ugarrio.arqui.product.domain.model;

import es.ugarrio.arqui.product.domain.exception.InvalidProductDataException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** I-1: el precio vigente es siempre &gt; 0, escala &le; 2 y en moneda soportada (fase 1: EUR). */
@DisplayName("Money (VO precio) — I-1")
class MoneyTest {

    private static Money eur(String amount) {
        return Money.of(new BigDecimal(amount), "EUR");
    }

    @Nested
    @DisplayName("importes válidos")
    class Valid {

        @Test
        @DisplayName("acepta un importe positivo con 2 decimales")
        void acceptsPositiveTwoDecimals() {
            var money = eur("29.99");
            assertThat(money.amount()).isEqualByComparingTo("29.99");
            assertThat(money.currency()).isEqualTo("EUR");
        }

        @Test
        @DisplayName("acepta importes sin decimales y con 1 decimal (escala < 2)")
        void acceptsLowerScale() {
            assertThat(eur("10").amount()).isEqualByComparingTo("10");
            assertThat(eur("10.5").amount()).isEqualByComparingTo("10.5");
        }

        @Test
        @DisplayName("acepta el céntimo mínimo (0.01)")
        void acceptsMinimalPositive() {
            assertThat(eur("0.01").amount()).isEqualByComparingTo("0.01");
        }
    }

    @Nested
    @DisplayName("importes rechazados")
    class Invalid {

        @Test
        @DisplayName("rechaza importe nulo")
        void rejectsNullAmount() {
            assertThatThrownBy(() -> Money.of(null, "EUR"))
                    .isInstanceOf(InvalidProductDataException.class)
                    .hasMessageContaining("obligatorio");
        }

        @Test
        @DisplayName("rechaza importe cero (I-1: > 0)")
        void rejectsZero() {
            assertThatThrownBy(() -> eur("0"))
                    .isInstanceOf(InvalidProductDataException.class)
                    .hasMessageContaining("mayor que cero");
        }

        @Test
        @DisplayName("rechaza importe negativo (I-1: > 0)")
        void rejectsNegative() {
            assertThatThrownBy(() -> eur("-1.00"))
                    .isInstanceOf(InvalidProductDataException.class)
                    .hasMessageContaining("mayor que cero");
        }

        @Test
        @DisplayName("rechaza más de 2 decimales de escala")
        void rejectsMoreThanTwoDecimals() {
            assertThatThrownBy(() -> eur("29.999"))
                    .isInstanceOf(InvalidProductDataException.class)
                    .hasMessageContaining("2 decimales");
        }

        @ParameterizedTest
        @ValueSource(strings = {"USD", "GBP", "eur", "EURO", ""})
        @DisplayName("rechaza monedas no soportadas (fase 1: solo EUR)")
        void rejectsUnsupportedCurrency(String currency) {
            assertThatThrownBy(() -> Money.of(new BigDecimal("10.00"), currency))
                    .isInstanceOf(InvalidProductDataException.class)
                    .hasMessageContaining("Moneda no soportada");
        }

        @Test
        @DisplayName("rechaza moneda nula")
        void rejectsNullCurrency() {
            assertThatThrownBy(() -> Money.of(new BigDecimal("10.00"), null))
                    .isInstanceOf(InvalidProductDataException.class)
                    .hasMessageContaining("Moneda no soportada");
        }
    }

    @Test
    @DisplayName("dos Money con mismo importe y moneda son iguales (VO por valor)")
    void valueEquality() {
        assertThat(eur("29.99")).isEqualTo(eur("29.99"));
    }
}
