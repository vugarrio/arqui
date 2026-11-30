package es.ugarrio.arqui.product.domain.model;

import es.ugarrio.arqui.product.domain.exception.InvalidProductDataException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * I-2: identidad comercial única e inmutable. Formato: [A-Z0-9][A-Z0-9-]{2,39}
 * (mayúsculas/dígitos/guiones, 3-40 caracteres, empieza por alfanumérico).
 */
@DisplayName("Sku (VO identidad comercial) — I-2")
class SkuTest {

    @ParameterizedTest
    @ValueSource(strings = {"ABC", "SKU-0001", "A12", "PROD-2026-XYZ", "0AB", "123"})
    @DisplayName("acepta SKUs con formato válido")
    void acceptsValidFormats(String value) {
        assertThat(Sku.of(value).value()).isEqualTo(value);
    }

    @Test
    @DisplayName("acepta exactamente 40 caracteres (límite superior)")
    void acceptsFortyChars() {
        var value = "A" + "0".repeat(39);
        assertThat(value).hasSize(40);
        assertThat(Sku.of(value).value()).isEqualTo(value);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "AB",          // 2 caracteres, por debajo del mínimo (3)
            "ab-1",        // minúsculas no permitidas
            "-ABC",        // no empieza por alfanumérico
            "SKU 001",     // espacio no permitido
            "SKU_001",     // guion bajo no permitido
            "SKU.001",     // punto no permitido
            "ÑOÑO1"        // caracteres fuera de [A-Z0-9-]
    })
    @DisplayName("rechaza formatos inválidos")
    void rejectsInvalidFormats(String value) {
        assertThatThrownBy(() -> Sku.of(value))
                .isInstanceOf(InvalidProductDataException.class)
                .hasMessageContaining("SKU inválido");
    }

    @Test
    @DisplayName("rechaza 41 caracteres (por encima del máximo)")
    void rejectsFortyOneChars() {
        var value = "A" + "0".repeat(40);
        assertThat(value).hasSize(41);
        assertThatThrownBy(() -> Sku.of(value))
                .isInstanceOf(InvalidProductDataException.class);
    }

    @Test
    @DisplayName("rechaza valor nulo")
    void rejectsNull() {
        assertThatThrownBy(() -> Sku.of(null))
                .isInstanceOf(InvalidProductDataException.class)
                .hasMessageContaining("SKU inválido");
    }

    @Test
    @DisplayName("dos SKU con el mismo valor son iguales (VO por valor)")
    void valueEquality() {
        assertThat(Sku.of("SKU-0001")).isEqualTo(Sku.of("SKU-0001"));
    }

    // --- HUECO DE DISEÑO documentado ---
    // Sku NO normaliza (ni trim ni uppercase): el design habla de "normalización si la hay",
    // pero el código real solo VALIDA el formato exacto. Este test fija ese comportamiento:
    // un valor con espacios alrededor o en minúscula se RECHAZA, no se corrige.
    // Consecuencia: la normalización (si se quiere) debe ocurrir aguas arriba (application/adapter),
    // no en el VO. Cambiar esto es territorio de arch21.
    @Test
    @DisplayName("HUECO: no normaliza — un SKU con espacios alrededor se rechaza, no se recorta")
    void doesNotTrimOrNormalize() {
        assertThatThrownBy(() -> Sku.of(" SKU-0001 "))
                .isInstanceOf(InvalidProductDataException.class);
        assertThatThrownBy(() -> Sku.of("sku-0001"))
                .isInstanceOf(InvalidProductDataException.class);
    }
}
