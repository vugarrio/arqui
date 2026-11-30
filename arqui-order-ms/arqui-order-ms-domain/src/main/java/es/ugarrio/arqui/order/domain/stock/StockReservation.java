package es.ugarrio.arqui.order.domain.stock;

import es.ugarrio.arqui.order.domain.exception.InvalidOrderDataException;
import es.ugarrio.arqui.order.domain.shared.OrderId;
import com.github.f4b6a3.uuid.UuidCreator;

import java.time.Instant;
import java.util.UUID;

/**
 * Reserva de stock — entidad DENTRO de la frontera del agregado StockItem: solo el
 * agregado la crea y la resuelve. Muta de estado vía {@link StockItem}.
 */
public class StockReservation {

    private final UUID id;
    private final OrderId orderId;
    private final int quantity;
    private ReservationState state;

    private StockReservation(UUID id, OrderId orderId, int quantity, ReservationState state) {
        if (orderId == null) {
            throw new InvalidOrderDataException("La reserva requiere pedido");
        }
        if (quantity < 1) {
            throw new InvalidOrderDataException("La reserva requiere cantidad >= 1: " + quantity);
        }
        this.id = id;
        this.orderId = orderId;
        this.quantity = quantity;
        this.state = state;
    }

    static StockReservation active(OrderId orderId, int quantity, Instant expiresAt) {
        return new StockReservation(UuidCreator.getTimeOrderedEpoch(), orderId, quantity,
                new ReservationState.Active(expiresAt));
    }

    public static StockReservation reconstitute(UUID id, OrderId orderId, int quantity,
                                                ReservationState state) {
        return new StockReservation(id, orderId, quantity, state);
    }

    void confirm(Instant now) {
        this.state = new ReservationState.Confirmed(now);
    }

    void release(Instant now) {
        this.state = new ReservationState.Released(now);
    }

    public boolean isActive() {
        return state instanceof ReservationState.Active;
    }

    public UUID id() {
        return id;
    }

    public OrderId orderId() {
        return orderId;
    }

    public int quantity() {
        return quantity;
    }

    public ReservationState state() {
        return state;
    }
}
