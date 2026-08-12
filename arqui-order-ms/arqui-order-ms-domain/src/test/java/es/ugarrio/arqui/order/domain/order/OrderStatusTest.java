package es.ugarrio.arqui.order.domain.order;

import es.ugarrio.arqui.order.domain.exception.InvalidOrderDataException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Etiquetas de la máquina de estados (I-5) y validación de fechas obligatorias. */
class OrderStatusTest {

    private static final Instant T = Instant.parse("2026-07-08T10:00:00Z");

    @Test
    @DisplayName("cada estado tiene su etiqueta de negocio")
    void labelsMapCorrectly() {
        assertThat(new OrderStatus.PendingPayment(T).label()).isEqualTo("PENDING_PAYMENT");
        assertThat(new OrderStatus.Paid(T).label()).isEqualTo("PAID");
        assertThat(new OrderStatus.Shipped(T).label()).isEqualTo("SHIPPED");
        assertThat(new OrderStatus.Delivered(T).label()).isEqualTo("DELIVERED");
        assertThat(new OrderStatus.Expired(T).label()).isEqualTo("EXPIRED");
        assertThat(new OrderStatus.PaymentFailed(T).label()).isEqualTo("PAYMENT_FAILED");
        assertThat(new OrderStatus.Cancelled(T, "motivo").label()).isEqualTo("CANCELLED");
    }

    @Test
    @DisplayName("PendingPayment exige expiresAt")
    void pendingRequiresExpiresAt() {
        assertThatThrownBy(() -> new OrderStatus.PendingPayment(null))
                .isInstanceOf(InvalidOrderDataException.class);
    }

    @Test
    @DisplayName("cada estado terminal exige su fecha")
    void terminalStatesRequireDate() {
        assertThatThrownBy(() -> new OrderStatus.Paid(null)).isInstanceOf(InvalidOrderDataException.class);
        assertThatThrownBy(() -> new OrderStatus.Expired(null)).isInstanceOf(InvalidOrderDataException.class);
        assertThatThrownBy(() -> new OrderStatus.PaymentFailed(null)).isInstanceOf(InvalidOrderDataException.class);
        assertThatThrownBy(() -> new OrderStatus.Delivered(null)).isInstanceOf(InvalidOrderDataException.class);
        assertThatThrownBy(() -> new OrderStatus.Cancelled(null, "x")).isInstanceOf(InvalidOrderDataException.class);
    }
}
