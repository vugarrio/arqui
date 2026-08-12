package es.ugarrio.arqui.order.infrastructure.persistence;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jdbc.test.autoconfigure.DataJdbcTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Las migraciones se prueban en CI (liquibase.md §6.8): un changeset roto muere aquí y no
 * en la base de datos de nadie.
 *
 * Levanta un PostgreSQL LIMPIO y deja que la autoconfiguración de Liquibase aplique el
 * master completo al arrancar el contexto. Si el changelog no parsea, si un SQL es inválido
 * o si una preCondition falla, el contexto no arranca y el test se cae.
 */
@DataJdbcTest
@Testcontainers(disabledWithoutDocker = true)
@DisplayName("Migraciones Liquibase de orderdb")
class LiquibaseMigrationsIntegrationTest {

    /** Sin datos previos: es exactamente el caso de un despliegue en una BD nueva. */
    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16-alpine")
            // El puerto mapeado tarda en abrirse con Rancher Desktop y Liquibase arranca
            // antes de que esté listo: hay que esperar al puerto del HOST, no al log.
            .waitingFor(Wait.forListeningPort());

    private static final List<String> TABLAS_ESPERADAS = List.of("orders", "order_line", "stock_item", "stock_reservation", "stock_movement", "product_replica", "pay_payment_intent", "pay_payment_event", "promo_coupon", "promo_redemption", "outbox", "processed_events", "md_tax_rate");

    /** Cuántos changesets hay en orderdb. Si añades uno, este número sube: es deliberado. */
    private static final int CHANGESETS = 16;

    @Autowired
    JdbcTemplate jdbc;

    @Test
    @DisplayName("el master crea el esquema completo en una base limpia")
    void elMasterCreaElEsquemaCompleto() {
        var existentes = jdbc.queryForList(
                "SELECT table_name FROM information_schema.tables WHERE table_schema = 'public'",
                String.class);

        assertThat(existentes).containsAll(TABLAS_ESPERADAS);
    }

    @Test
    @DisplayName("cada changeset queda registrado como aplicado")
    void cadaChangesetQuedaRegistrado() {
        var total = jdbc.queryForObject("SELECT count(*) FROM databasechangelog", Integer.class);
        assertThat(total)
                .as("changesets registrados en DATABASECHANGELOG")
                .isEqualTo(CHANGESETS);

        var noAplicados = jdbc.queryForList(
                "SELECT id FROM databasechangelog WHERE exectype NOT IN ('EXECUTED', 'MARK_RAN')",
                String.class);
        assertThat(noAplicados).isEmpty();
    }

    @Test
    @DisplayName("no queda el lock de migración tomado")
    void noQuedaLockTomado() {
        var bloqueado = jdbc.queryForObject(
                "SELECT bool_or(locked) FROM databasechangeloglock", Boolean.class);
        assertThat(bloqueado)
                .as("un lock huérfano bloquea el arranque de todos los pods")
                .isFalse();
    }
}
