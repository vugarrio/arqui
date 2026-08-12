package es.ugarrio.arqui.order.domain.stock;

import es.ugarrio.arqui.order.domain.exception.InsufficientStockException;
import es.ugarrio.arqui.order.domain.exception.InvalidOrderDataException;
import es.ugarrio.arqui.order.domain.exception.InvalidStockOperationException;
import es.ugarrio.arqui.order.domain.shared.OrderId;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Aggregate root del stock físico (order-ms es el dueño — architecture.md).
 * Identidad = productId de la réplica. Los digitales NO tienen StockItem.
 *
 * disponible = on_hand − Σ reservas ACTIVE (I-7): cálculo, nunca columna.
 * on_hand solo cambia por entrada de gestor, ajuste o confirmación de venta, y todo
 * cambio acumula un {@link StockMovement} que la application persiste (I-11).
 *
 * Concurrencia de campaña: la protección real de I-7 es el lock pesimista por producto
 * en el adapter ({@code findByIdsLocking}, diseño §4.3); este agregado garantiza el
 * invariante DENTRO de la transacción que lo cargó.
 */
public class StockItem {

    private final UUID productId;
    private int onHand;
    private final List<StockReservation> reservations;
    private final List<StockMovement> pendingMovements = new ArrayList<>();

    /**
     * Reservas creadas o mutadas desde la última carga (D-5): el adapter persiste SOLO estas
     * con INSERT/UPDATE directo, no el agregado completo. reserve/confirmReservation/
     * releaseReservation son las únicas que escriben aquí.
     */
    private final List<StockReservation> dirtyReservations = new ArrayList<>();

    /**
     * Token de concurrencia opaco (@Version). No es lógica de negocio: solo lo transporta el
     * agregado para que el save use la versión leída al cargar, no una releída de BD. 0 en alta.
     */
    private long version;

    private StockItem(UUID productId, int onHand, List<StockReservation> reservations, long version) {
        if (productId == null) {
            throw new InvalidOrderDataException("El stock requiere productId");
        }
        if (onHand < 0) {
            throw new InvalidOrderDataException("on_hand no puede ser negativo (I-7)");
        }
        this.productId = productId;
        this.onHand = onHand;
        this.reservations = new ArrayList<>(reservations);
        this.version = version;
    }

    /**
     * Alta al consumir ProductPublished de un físico (flujo 2d, A-9): existe pero no es
     * comprable hasta la primera reposición del gestor.
     */
    public static StockItem register(UUID productId) {
        return new StockItem(productId, 0, List.of(), 0L);
    }

    public static StockItem reconstitute(UUID productId, int onHand,
                                         List<StockReservation> reservations, long version) {
        return new StockItem(productId, onHand, reservations, version);
    }

    /** I-7: disponible, calculado. */
    public int available() {
        int reserved = reservations.stream()
                .filter(StockReservation::isActive)
                .mapToInt(StockReservation::quantity)
                .sum();
        return onHand - reserved;
    }

    /** UC-10: entrada de mercancía. */
    public void receive(int quantity, String reference, String actor, Instant now) {
        if (quantity < 1) {
            throw new InvalidStockOperationException("La entrada de stock exige cantidad >= 1: " + quantity);
        }
        this.onHand += quantity;
        pendingMovements.add(new StockMovement(StockMovementId.newId(), productId,
                StockMovementType.RECEIPT, quantity, onHand, reference, actor, now));
    }

    /** Checkout (I-6/I-7): nunca por encima del disponible. */
    public void reserve(OrderId orderId, int quantity, Instant expiresAt) {
        if (quantity < 1) {
            throw new InvalidStockOperationException("La reserva exige cantidad >= 1: " + quantity);
        }
        if (quantity > available()) {
            throw new InsufficientStockException(productId, quantity, available());
        }
        var reservation = StockReservation.active(orderId, quantity, expiresAt);
        reservations.add(reservation);
        dirtyReservations.add(reservation);
    }

    /** Pago autorizado (I-8, I-10): la reserva se consuma y on_hand baja (movimiento VENTA). */
    public void confirmReservation(OrderId orderId, Instant now) {
        var reservation = activeReservationOf(orderId)
                .orElseThrow(() -> new InvalidStockOperationException(
                        "No hay reserva activa del pedido " + orderId.value() + " sobre " + productId));
        reservation.confirm(now);
        dirtyReservations.add(reservation);
        this.onHand -= reservation.quantity();
        if (onHand < 0) {
            // No debería ocurrir si I-7 se respetó al reservar; cinturón y tirantes.
            throw new InvalidStockOperationException("Confirmación dejaría on_hand negativo (I-7)");
        }
        pendingMovements.add(new StockMovement(StockMovementId.newId(), productId,
                StockMovementType.SALE, -reservation.quantity(), onHand,
                orderId.value().toString(), "system", now));
    }

    /**
     * Expiración o fallo definitivo (I-8). Idempotente a propósito: si la reserva ya está
     * resuelta es un no-op — la carrera timer/callback no debe tumbar ninguna de las dos
     * transacciones.
     */
    public void releaseReservation(OrderId orderId, Instant now) {
        activeReservationOf(orderId).ifPresent(r -> {
            r.release(now);
            dirtyReservations.add(r);
        });
    }

    public List<StockMovement> pullMovements() {
        var movements = List.copyOf(pendingMovements);
        pendingMovements.clear();
        return movements;
    }

    /** D-5: reservas creadas/mutadas desde la última carga. Las consume el adapter en save(). */
    public List<StockReservation> pullReservationChanges() {
        var changes = List.copyOf(dirtyReservations);
        dirtyReservations.clear();
        return changes;
    }

    private java.util.Optional<StockReservation> activeReservationOf(OrderId orderId) {
        return reservations.stream()
                .filter(r -> r.orderId().equals(orderId) && r.isActive())
                .findFirst();
    }

    public UUID productId() {
        return productId;
    }

    public int onHand() {
        return onHand;
    }

    public List<StockReservation> reservations() {
        return List.copyOf(reservations);
    }

    /** Token de concurrencia (@Version). Opaco: no participa en ninguna regla de negocio. */
    public long version() {
        return version;
    }

    /**
     * Sincroniza el token de concurrencia con el valor devuelto por la persistencia tras save.
     * Lo llama SOLO el adapter JDBC. No es lógica de negocio.
     */
    public void applyPersistedVersion(long persistedVersion) {
        this.version = persistedVersion;
    }
}
