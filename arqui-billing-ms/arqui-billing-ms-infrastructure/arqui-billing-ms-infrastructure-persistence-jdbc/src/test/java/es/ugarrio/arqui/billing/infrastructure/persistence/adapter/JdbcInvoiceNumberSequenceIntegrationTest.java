package es.ugarrio.arqui.billing.infrastructure.persistence.adapter;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jdbc.test.autoconfigure.DataJdbcTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.IntStream;
import java.util.stream.LongStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * EL test clave del diseño (§10.4): numeración correlativa SIN HUECOS (I-1) bajo
 * concurrencia real y con rollback. Las transacciones se manejan a mano
 * (TransactionTemplate + NOT_SUPPORTED en los tests) porque el lock FOR UPDATE y el
 * rollback solo se observan con transacciones REALES que comiten o deshacen — el
 * rollback automático de @DataJdbcTest los escondería.
 */
@DataJdbcTest
@Import(JdbcInvoiceNumberSequence.class)
@Testcontainers(disabledWithoutDocker = true)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class JdbcInvoiceNumberSequenceIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16-alpine")
            // El puerto mapeado tarda en abrirse con Rancher Desktop: esperar al log del
            // servidor no basta, hay que esperar al puerto del HOST o Liquibase arranca antes.
            .waitingFor(Wait.forListeningPort());

    @Autowired
    JdbcInvoiceNumberSequence sequence;

    @Autowired
    PlatformTransactionManager transactionManager;

    @Autowired
    JdbcClient jdbcClient;

    private TransactionTemplate tx;

    @BeforeEach
    void setUp() {
        tx = new TransactionTemplate(transactionManager);
        jdbcClient.sql("DELETE FROM invoice_series").update();
    }

    @Test
    void asignaCorrelativosDesdeUnoYCreaLaSeriePerezosamente() {
        Long first = tx.execute(s -> sequence.next("F2026"));
        Long second = tx.execute(s -> sequence.next("F2026"));
        // Serie nueva (cambio de año): contador propio desde 1
        Long otherSeries = tx.execute(s -> sequence.next("F2027"));

        assertThat(first).isEqualTo(1);
        assertThat(second).isEqualTo(2);
        assertThat(otherSeries).isEqualTo(1);
    }

    @Test
    void elRollbackDevuelveElNumeroAlContador() {
        // I-1: si la emisión falla tras asignar número, el número NO se consume —
        // exactamente lo que una SEQUENCE de Postgres no puede garantizar.
        assertThatThrownBy(() -> tx.executeWithoutResult(s -> {
            sequence.next("F2026");
            throw new RuntimeException("la emisión falló después de asignar número");
        })).hasMessageContaining("la emisión falló");

        Long afterRollback = tx.execute(s -> sequence.next("F2026"));
        assertThat(afterRollback)
                .as("la siguiente emisión reutiliza el número devuelto por el rollback")
                .isEqualTo(1);
    }

    @Test
    void veinteEmisionesConcurrentesProducenUnoAVeinteSinHuecosNiDuplicados() throws Exception {
        int emissions = 20;
        List<Long> assigned;
        try (ExecutorService executor = Executors.newFixedThreadPool(8)) {
            List<Future<Long>> futures = IntStream.range(0, emissions)
                    .mapToObj(i -> executor.submit(() -> tx.execute(s -> sequence.next("F2026"))))
                    .toList();
            assigned = futures.stream().map(f -> {
                try {
                    return f.get();
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            }).toList();
        }

        assertThat(assigned)
                .as("los 20 números son exactamente 1..20: sin huecos ni duplicados")
                .containsExactlyInAnyOrderElementsOf(LongStream.rangeClosed(1, emissions).boxed().toList());

        Long committed = jdbcClient.sql("SELECT last_number FROM invoice_series WHERE series = 'F2026'")
                .query(Long.class).single();
        assertThat(committed).isEqualTo(emissions);
    }
}
