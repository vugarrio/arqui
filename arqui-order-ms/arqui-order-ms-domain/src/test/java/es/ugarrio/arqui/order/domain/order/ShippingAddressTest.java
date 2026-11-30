package es.ugarrio.arqui.order.domain.order;

import es.ugarrio.arqui.order.domain.exception.InvalidOrderDataException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** VO de dirección: validación sintáctica, countryCode ISO 3166-1 alfa-2, line2 opcional. */
class ShippingAddressTest {

    private static ShippingAddress addressWith(String countryCode) {
        return new ShippingAddress("Ana", "Calle 1", null, "28013", "Madrid", "Madrid", countryCode, "600123456");
    }

    @Test
    @DisplayName("una dirección completa con countryCode ISO válido se acepta")
    void validAddressAccepted() {
        assertThatCode(() -> addressWith("ES")).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("line2 es la única opcional")
    void line2IsOptional() {
        assertThatCode(() -> new ShippingAddress("Ana", "Calle 1", null, "28013",
                "Madrid", "Madrid", "ES", "600123456")).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("countryCode en minúsculas se rechaza (debe ser mayúsculas ISO)")
    void lowercaseCountryRejected() {
        assertThatThrownBy(() -> addressWith("es"))
                .isInstanceOf(InvalidOrderDataException.class)
                .hasMessageContaining("país");
    }

    @Test
    @DisplayName("countryCode de 3 letras se rechaza")
    void threeLetterCountryRejected() {
        assertThatThrownBy(() -> addressWith("ESP"))
                .isInstanceOf(InvalidOrderDataException.class);
    }

    @Test
    @DisplayName("countryCode null se rechaza")
    void nullCountryRejected() {
        assertThatThrownBy(() -> addressWith(null))
                .isInstanceOf(InvalidOrderDataException.class);
    }

    @Test
    @DisplayName("destinatario en blanco se rechaza")
    void blankRecipientRejected() {
        assertThatThrownBy(() -> new ShippingAddress("  ", "Calle 1", null, "28013",
                "Madrid", "Madrid", "ES", "600"))
                .isInstanceOf(InvalidOrderDataException.class)
                .hasMessageContaining("destinatario");
    }

    @Test
    @DisplayName("calle en blanco se rechaza")
    void blankStreetRejected() {
        assertThatThrownBy(() -> new ShippingAddress("Ana", "", null, "28013",
                "Madrid", "Madrid", "ES", "600"))
                .isInstanceOf(InvalidOrderDataException.class)
                .hasMessageContaining("calle");
    }

    @Test
    @DisplayName("teléfono en blanco se rechaza")
    void blankPhoneRejected() {
        assertThatThrownBy(() -> new ShippingAddress("Ana", "Calle 1", null, "28013",
                "Madrid", "Madrid", "ES", " "))
                .isInstanceOf(InvalidOrderDataException.class)
                .hasMessageContaining("teléfono");
    }
}
