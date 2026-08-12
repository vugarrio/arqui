package es.ugarrio.arqui.order.domain.stock;

import es.ugarrio.arqui.order.domain.exception.InsufficientStockException;
import es.ugarrio.arqui.order.domain.exception.InvalidStockOperationException;
import es.ugarrio.arqui.order.domain.shared.OrderId;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.UUID;

import static es.ugarrio.arqui.order.domain.fixture.StockFixture.NOW;
import static es.ugarrio.arqui.order.domain.fixture.StockFixture.stockWith;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Agregado StockItem: disponible = on_hand − reservas activas (I-7), desenlace de reserva
 * CONFIRMED xor RELEASED (I-8), idempotencia de release, movimientos auditados (I-11).
 */
class StockItemTest {

    private static final Instant EXPIRES = NOW.plusSeconds(900);

    @Nested
    @DisplayName("Registro y entrada (UC-10, A-9)")
    class RegisterAndReceive {

        @Test
        @DisplayName("A-9: un stock recién registrado nace a 0 (existe pero no comprable)")
        void registerStartsAtZero() {
            var item = StockItem.register(UUID.randomUUID());
            assertThat(item.onHand()).isZero();
            assertThat(item.available()).isZero();
        }

        @Test
        @DisplayName("I-11: la entrada suma on_hand y deja un movimiento RECEIPT auditado")
        void receiveAddsAndAudits() {
            var item = StockItem.register(UUID.randomUUID());
            item.receive(10, "albaran-001", "gestor-1", NOW);

            assertThat(item.onHand()).isEqualTo(10);
            var movements = item.pullMovements();
            assertThat(movements).hasSize(1);
            assertThat(movements.getFirst().type()).isEqualTo(StockMovementType.RECEIPT);
            assertThat(movements.getFirst().quantityDelta()).isEqualTo(10);
            assertThat(movements.getFirst().onHandAfter()).isEqualTo(10);
        }

        @Test
        @DisplayName("una entrada de 0 o negativa se rechaza")
        void receiveZeroRejected() {
            var item = StockItem.register(UUID.randomUUID());
            assertThatThrownBy(() -> item.receive(0, "ref", "gestor", NOW))
                    .isInstanceOf(InvalidStockOperationException.class);
        }

        @Test
        @DisplayName("D-10: el movimiento nace con identidad propia, generada en el dominio")
        void movementCarriesItsOwnIdentity() {
            var item = stockWith(10);
            item.receive(5, "albaran-002", "gestor-1", NOW);
            item.receive(3, "albaran-003", "gestor-1", NOW);

            var movements = item.pullMovements();
            assertThat(movements).hasSize(2);
            assertThat(movements).allSatisfy(m -> assertThat(m.id()).isNotNull());
            // Dos asientos distintos no comparten identidad: ya son referenciables sin persistir
            assertThat(movements.getFirst().id()).isNotEqualTo(movements.getLast().id());
        }
    }

    @Nested
    @DisplayName("Reserva (I-6, I-7)")
    class Reserve {

        @Test
        @DisplayName("I-7: reservar baja el disponible pero no el on_hand")
        void reserveLowersAvailableNotOnHand() {
            var item = stockWith(10);
            item.reserve(OrderId.newId(), 3, EXPIRES);

            assertThat(item.available()).isEqualTo(7);
            assertThat(item.onHand()).isEqualTo(10);
        }

        @Test
        @DisplayName("I-7: no se puede reservar por encima del disponible")
        void cannotReserveAboveAvailable() {
            var item = stockWith(5);
            assertThatThrownBy(() -> item.reserve(OrderId.newId(), 6, EXPIRES))
                    .isInstanceOf(InsufficientStockException.class);
        }

        @Test
        @DisplayName("I-7: reservar exactamente el disponible deja disponible en 0 (borde)")
        void reserveExactlyAvailable() {
            var item = stockWith(5);
            item.reserve(OrderId.newId(), 5, EXPIRES);
            assertThat(item.available()).isZero();
        }

        @Test
        @DisplayName("I-7: dos reservas activas restan ambas del disponible")
        void twoActiveReservationsBothReduceAvailable() {
            var item = stockWith(10);
            item.reserve(OrderId.newId(), 3, EXPIRES);
            item.reserve(OrderId.newId(), 4, EXPIRES);
            assertThat(item.available()).isEqualTo(3);
        }

        @Test
        @DisplayName("reservar 0 se rechaza")
        void reserveZeroRejected() {
            var item = stockWith(10);
            assertThatThrownBy(() -> item.reserve(OrderId.newId(), 0, EXPIRES))
                    .isInstanceOf(InvalidStockOperationException.class);
        }
    }

    @Nested
    @DisplayName("Confirmar reserva — pago autorizado (I-8, I-10, I-11)")
    class Confirm {

        @Test
        @DisplayName("I-8/I-11: confirmar consuma la reserva, baja on_hand y deja movimiento SALE")
        void confirmConsumesReservation() {
            var item = stockWith(10);
            var orderId = OrderId.newId();
            item.reserve(orderId, 3, EXPIRES);

            item.confirmReservation(orderId, NOW.plusSeconds(60));

            assertThat(item.onHand()).isEqualTo(7);
            assertThat(item.available()).isEqualTo(7); // ya no hay reserva activa
            var movements = item.pullMovements();
            assertThat(movements).hasSize(1);
            assertThat(movements.getFirst().type()).isEqualTo(StockMovementType.SALE);
            assertThat(movements.getFirst().quantityDelta()).isEqualTo(-3);
        }

        @Test
        @DisplayName("la reserva confirmada pasa a estado CONFIRMED")
        void confirmedReservationStateIsConfirmed() {
            var item = stockWith(10);
            var orderId = OrderId.newId();
            item.reserve(orderId, 2, EXPIRES);
            item.confirmReservation(orderId, NOW.plusSeconds(60));

            var reservation = item.reservations().getFirst();
            assertThat(reservation.state()).isInstanceOf(ReservationState.Confirmed.class);
        }

        @Test
        @DisplayName("confirmar sin reserva activa del pedido se rechaza")
        void confirmWithoutActiveReservationRejected() {
            var item = stockWith(10);
            assertThatThrownBy(() -> item.confirmReservation(OrderId.newId(), NOW))
                    .isInstanceOf(InvalidStockOperationException.class);
        }
    }

    @Nested
    @DisplayName("Liberar reserva — expiración / fallo (I-8, idempotente)")
    class Release {

        @Test
        @DisplayName("I-8: liberar devuelve el disponible y deja la reserva RELEASED")
        void releaseRestoresAvailable() {
            var item = stockWith(10);
            var orderId = OrderId.newId();
            item.reserve(orderId, 4, EXPIRES);
            assertThat(item.available()).isEqualTo(6);

            item.releaseReservation(orderId, NOW.plusSeconds(900));

            assertThat(item.available()).isEqualTo(10);
            assertThat(item.reservations().getFirst().state()).isInstanceOf(ReservationState.Released.class);
        }

        @Test
        @DisplayName("liberar es idempotente: liberar una reserva ya resuelta es no-op")
        void releaseIsIdempotent() {
            var item = stockWith(10);
            var orderId = OrderId.newId();
            item.reserve(orderId, 4, EXPIRES);
            item.releaseReservation(orderId, NOW.plusSeconds(900));

            // segundo release sobre la misma reserva ya RELEASED: sin excepción, sigue liberada
            item.releaseReservation(orderId, NOW.plusSeconds(1000));
            assertThat(item.available()).isEqualTo(10);
        }

        @Test
        @DisplayName("liberar sobre un pedido sin reserva es no-op (no lanza, la carrera timer/callback está cubierta)")
        void releaseUnknownOrderIsNoOp() {
            var item = stockWith(10);
            item.releaseReservation(OrderId.newId(), NOW);
            assertThat(item.available()).isEqualTo(10);
        }

        @Test
        @DisplayName("I-8: tras confirmar, un release del mismo pedido es no-op (desenlace ya CONFIRMED, xor)")
        void releaseAfterConfirmIsNoOp() {
            var item = stockWith(10);
            var orderId = OrderId.newId();
            item.reserve(orderId, 3, EXPIRES);
            item.confirmReservation(orderId, NOW.plusSeconds(60));
            item.pullMovements();

            item.releaseReservation(orderId, NOW.plusSeconds(900));
            // sigue vendida: on_hand no vuelve a subir
            assertThat(item.onHand()).isEqualTo(7);
            assertThat(item.reservations().getFirst().state()).isInstanceOf(ReservationState.Confirmed.class);
        }
    }
}
