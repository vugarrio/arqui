package es.ugarrio.arqui.user.infrastructure.persistence;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Las migraciones se prueban en CI (liquibase.md §6.8): un changeset roto muere aquí y no
 * en la base de datos de nadie.
 *
 * Hasta 2026-08-10 los tests de user-ms iban con H2 + ddl-auto: create-drop y Liquibase
 * DESACTIVADO, así que sus changesets no los ejecutaba nadie. Aquí se levanta un PostgreSQL
 * real y limpio, Liquibase aplica el master completo con contexts=local y Hibernate valida
 * ({@code ddl-auto: validate}) que las @Entity cuadran con el esquema resultante: si una
 * entidad y su tabla divergen, el contexto no arranca.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers(disabledWithoutDocker = true)
@DisplayName("Migraciones Liquibase de userdb")
class LiquibaseMigrationsIntegrationTest {

    /** Sin datos previos: es exactamente el caso de un despliegue en una BD nueva. */
    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine")
            // El puerto mapeado tarda en abrirse con Rancher Desktop y Liquibase arranca
            // antes de que esté listo: hay que esperar al puerto del HOST, no al log.
            .waitingFor(Wait.forListeningPort());

    private static final List<String> TABLAS_ESPERADAS = List.of("users", "roles", "user_roles");

    /** DDL (001, 002) + los 4 seeds DML (101-104). Si añades un changeset, este número sube. */
    private static final int CHANGESETS = 6;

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
    @DisplayName("los seeds de context=local siembran los roles de referencia")
    void losSeedsLocalSiembranLosRoles() {
        var roles = jdbc.queryForList("SELECT count(*) FROM roles", Integer.class);
        assertThat(roles.get(0))
                .as("el seed 101 es de datos de referencia, no de desarrollo")
                .isPositive();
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
