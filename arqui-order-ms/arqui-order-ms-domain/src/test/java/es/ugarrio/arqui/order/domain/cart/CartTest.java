package es.ugarrio.arqui.order.domain.cart;

import es.ugarrio.arqui.order.domain.exception.InvalidOrderDataException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Agregado de sesión Cart (I-15): productId + cantidad, sin precio ni nombre. */
class CartTest {

    private static final Instant NOW = Instant.parse("2026-07-08T10:00:00Z");

    @Test
    @DisplayName("un carrito nuevo está vacío")
    void emptyCartIsEmpty() {
        assertThat(Cart.empty("user-1").isEmpty()).isTrue();
    }

    @Test
    @DisplayName("el cartId es obligatorio")
    void cartIdRequired() {
        assertThatThrownBy(() -> Cart.empty("  "))
                .isInstanceOf(InvalidOrderDataException.class);
    }

    @Test
    @DisplayName("UC-01: añadir un producto crea la línea")
    void addLineCreatesLine() {
        var cart = Cart.empty("user-1");
        var productId = UUID.randomUUID();
        cart.addLine(productId, 2, NOW);

        assertThat(cart.isEmpty()).isFalse();
        assertThat(cart.lines()).singleElement()
                .satisfies(l -> {
                    assertThat(l.productId()).isEqualTo(productId);
                    assertThat(l.quantity()).isEqualTo(2);
                });
    }

    @Test
    @DisplayName("UC-01: añadir un producto ya presente suma cantidades y conserva addedAt")
    void addLineAccumulates() {
        var cart = Cart.empty("user-1");
        var productId = UUID.randomUUID();
        cart.addLine(productId, 2, NOW);
        cart.addLine(productId, 3, NOW.plusSeconds(60));

        var line = cart.lines().getFirst();
        assertThat(line.quantity()).isEqualTo(5);
        assertThat(line.addedAt()).isEqualTo(NOW); // conserva el original
    }

    @Test
    @DisplayName("UC-03: cambiar cantidad de un producto ausente se rechaza")
    void changeQuantityOfMissingRejected() {
        var cart = Cart.empty("user-1");
        assertThatThrownBy(() -> cart.changeQuantity(UUID.randomUUID(), 5))
                .isInstanceOf(InvalidOrderDataException.class);
    }

    @Test
    @DisplayName("UC-03: quitar la última línea deja el carrito vacío")
    void removeLastLineEmptiesCart() {
        var cart = Cart.empty("user-1");
        var productId = UUID.randomUUID();
        cart.addLine(productId, 1, NOW);
        cart.removeLine(productId);

        assertThat(cart.isEmpty()).isTrue();
    }

    @Test
    @DisplayName("quitar un producto ausente se rechaza")
    void removeMissingRejected() {
        var cart = Cart.empty("user-1");
        assertThatThrownBy(() -> cart.removeLine(UUID.randomUUID()))
                .isInstanceOf(InvalidOrderDataException.class);
    }

    @Test
    @DisplayName("I-15: una línea de carrito con cantidad 0 se rechaza")
    void cartLineZeroQuantityRejected() {
        assertThatThrownBy(() -> new CartLine(UUID.randomUUID(), 0, NOW))
                .isInstanceOf(InvalidOrderDataException.class);
    }
}
