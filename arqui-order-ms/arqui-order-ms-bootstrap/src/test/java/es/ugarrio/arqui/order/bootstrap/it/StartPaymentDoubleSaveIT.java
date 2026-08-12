package es.ugarrio.arqui.order.bootstrap.it;

import es.ugarrio.arqui.order.application.checkout.command.CheckoutCommand;
import es.ugarrio.arqui.order.application.payment.command.StartPaymentCommand;
import es.ugarrio.arqui.order.application.port.in.checkout.CheckoutUseCase;
import es.ugarrio.arqui.order.application.port.in.payment.StartPaymentUseCase;
import es.ugarrio.arqui.order.bootstrap.it.support.TestDataSeeder;
import es.ugarrio.arqui.order.domain.order.Order;
import es.ugarrio.arqui.order.domain.payment.PaymentIntent;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * IT del DOBLE SAVE de StartPayment (UC-06) contra Postgres real. El caso de uso guarda el
 * MISMO objeto PaymentIntent dos veces sin reasignarlo:
 *   create() → save() [INSERT, version 0→1] → submit() → save() [UPDATE, version 1].
 *
 * Los dos save van en transacciones SEPARADAS (el caso de uso no lleva proxy: entre ambos
 * hay una llamada HTTP al banco que no debe correr dentro de una transacción). Que la
 * versión sobreviva de un save al siguiente es justamente lo que este test comprueba:
 * viaja con el agregado en memoria, no con la sesión de base de datos.
 *
 * Con el bug del optimistic locking (el adapter releía la versión de BD antes de guardar) el
 * segundo save era un INSERT con version 0 → violación de PK o fila fantasma. Tras el fix la
 * versión viaja con el agregado y el adapter la sincroniza con applyPersistedVersion tras el
 * primer save: el segundo es un UPDATE limpio. Este test es la evidencia de que el flujo de
 * pago sigue funcionando con la versión como token de concurrencia.
 */
class StartPaymentDoubleSaveIT extends AbstractIntegrationTest {

    @Autowired
    private CheckoutUseCase checkoutUseCase;
    @Autowired
    private StartPaymentUseCase startPaymentUseCase;
    @Autowired
    private TestDataSeeder seeder;
    @Autowired
    private JdbcTemplate jdbc;

    private static CheckoutCommand.ShippingAddressData address() {
        return new CheckoutCommand.ShippingAddressData("Ana", "Calle 1", null, "28013",
                "Madrid", "Madrid", "ES", "600123456");
    }

    private Order aPendingPhysicalOrder(UUID userId) {
        var product = seeder.seedPhysicalProduct("SKU-SP-" + userId, "40.00");
        seeder.seedStock(product, 10);
        seeder.seedCart(userId, product, 2);
        return checkoutUseCase.execute(new CheckoutCommand(userId, "idem-sp-" + userId, address()));
    }

    @Test
    @DisplayName("StartPayment (create INSERT → submit UPDATE) deja UNA fila SUBMITTED con version 2")
    void doubleSaveWithinTransactionUpdatesInsteadOfInserting() {
        var userId = UUID.randomUUID();
        var order = aPendingPhysicalOrder(userId);

        PaymentIntent intent = startPaymentUseCase.execute(new StartPaymentCommand(order.id(), userId));

        // El agregado devuelto quedó en SUBMITTED (segundo save aplicado) y con la versión sincronizada.
        assertThat(intent.status().label()).isEqualTo("SUBMITTED");

        // UNA sola fila para el intento (el segundo save fue UPDATE, no un segundo INSERT).
        Integer rows = jdbc.queryForObject(
                "SELECT count(*) FROM pay_payment_intent WHERE id = ?", Integer.class, intent.id().value());
        assertThat(rows).isEqualTo(1);

        // Estado y versión persistidos. Spring Data JDBC incrementa @Version en cada save:
        // INSERT deja version 1, el UPDATE del segundo save deja version 2. Que sea 2 (y no 1)
        // es la prueba de que el segundo save fue un UPDATE real sobre la fila existente, no un
        // segundo INSERT (que habría reventado la PK o dejado la fila en version 1).
        String status = jdbc.queryForObject(
                "SELECT status FROM pay_payment_intent WHERE id = ?", String.class, intent.id().value());
        assertThat(status).isEqualTo("SUBMITTED");

        Long version = jdbc.queryForObject(
                "SELECT version FROM pay_payment_intent WHERE id = ?", Long.class, intent.id().value());
        assertThat(version).isEqualTo(2L);

        // Un solo intento en vuelo por pedido (I-12).
        Integer inFlight = jdbc.queryForObject(
                "SELECT count(*) FROM pay_payment_intent WHERE order_id = ? AND status IN ('CREATED','SUBMITTED')",
                Integer.class, order.id().value());
        assertThat(inFlight).isEqualTo(1);

        // Los dos asientos de auditoría (CREATED, SUBMITTED) se persistieron: el flujo entero corrió.
        Integer auditEntries = jdbc.queryForObject(
                "SELECT count(*) FROM pay_payment_event WHERE intent_id = ? AND type IN ('CREATED','SUBMITTED')",
                Integer.class, intent.id().value());
        assertThat(auditEntries).isEqualTo(2);
    }
}
