package es.ugarrio.arqui.order.domain.order;

import es.ugarrio.arqui.order.domain.exception.InvalidOrderDataException;
import es.ugarrio.arqui.order.domain.shared.Money;
import es.ugarrio.arqui.order.domain.shared.ProductType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Línea de pedido: snapshot inmutable (I-2), cantidad >= 1 (I-1), reglas físico/digital (I-9). */
class OrderLineTest {

    private static Money eur(String amount) {
        return Money.of(new BigDecimal(amount), "EUR");
    }

    private static OrderLine physical(int quantity, String unitPrice) {
        return new OrderLine(UUID.randomUUID(), "SKU-1", "Producto", ProductType.PHYSICAL,
                quantity, eur(unitPrice), "IVA_GENERAL", new BigDecimal("21"), null);
    }

    @Test
    @DisplayName("lineTotal = precio unitario × cantidad")
    void lineTotalMultiplies() {
        assertThat(physical(3, "10.00").lineTotal().amount()).isEqualByComparingTo("30.00");
    }

    @Test
    @DisplayName("I-1: cantidad 0 se rechaza")
    void zeroQuantityRejected() {
        assertThatThrownBy(() -> physical(0, "10.00"))
                .isInstanceOf(InvalidOrderDataException.class)
                .hasMessageContaining(">= 1");
    }

    @Test
    @DisplayName("I-1: cantidad negativa se rechaza")
    void negativeQuantityRejected() {
        assertThatThrownBy(() -> physical(-2, "10.00"))
                .isInstanceOf(InvalidOrderDataException.class);
    }

    @Test
    @DisplayName("precio unitario cero se rechaza (la línea exige PVP positivo)")
    void zeroPriceRejected() {
        assertThatThrownBy(() -> physical(1, "0.00"))
                .isInstanceOf(InvalidOrderDataException.class)
                .hasMessageContaining("mayor que cero");
    }

    @Test
    @DisplayName("I-9: una línea digital exige digitalAssetRef")
    void digitalRequiresAssetRef() {
        assertThatThrownBy(() -> new OrderLine(UUID.randomUUID(), "SKU", "eBook",
                ProductType.DIGITAL, 1, eur("9.99"), "IVA", new BigDecimal("21"), null))
                .isInstanceOf(InvalidOrderDataException.class)
                .hasMessageContaining("digitalAssetRef");
    }

    @Test
    @DisplayName("I-9: una línea física NO lleva digitalAssetRef")
    void physicalMustNotCarryAssetRef() {
        assertThatThrownBy(() -> new OrderLine(UUID.randomUUID(), "SKU", "Teclado",
                ProductType.PHYSICAL, 1, eur("9.99"), "IVA", new BigDecimal("21"), "s3://ref"))
                .isInstanceOf(InvalidOrderDataException.class)
                .hasMessageContaining("no lleva digitalAssetRef");
    }

    @Test
    @DisplayName("una línea digital válida con assetRef se acepta")
    void validDigitalLine() {
        assertThatCode(() -> new OrderLine(UUID.randomUUID(), "SKU", "eBook",
                ProductType.DIGITAL, 1, eur("9.99"), "IVA", new BigDecimal("21"), "s3://ref"))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("sku o nombre en blanco se rechazan (snapshot incompleto)")
    void blankSkuOrNameRejected() {
        assertThatThrownBy(() -> new OrderLine(UUID.randomUUID(), " ", "Nombre",
                ProductType.PHYSICAL, 1, eur("9.99"), "IVA", new BigDecimal("21"), null))
                .isInstanceOf(InvalidOrderDataException.class);
    }

    @Test
    @DisplayName("% de IVA negativo se rechaza")
    void negativeTaxRateRejected() {
        assertThatThrownBy(() -> new OrderLine(UUID.randomUUID(), "SKU", "Nombre",
                ProductType.PHYSICAL, 1, eur("9.99"), "IVA", new BigDecimal("-1"), null))
                .isInstanceOf(InvalidOrderDataException.class);
    }

    @Test
    @DisplayName("isPhysical distingue el tipo")
    void isPhysicalDistinguishesType() {
        assertThat(physical(1, "10.00").isPhysical()).isTrue();
    }
}
