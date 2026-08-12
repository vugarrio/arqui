package es.ugarrio.arqui.order.bootstrap.it;

import org.junit.jupiter.api.Tag;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.kafka.ConfluentKafkaContainer;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

/**
 * Base de los IT de flujo completo: levanta Postgres + Kafka + Redis REALES (Testcontainers)
 * y arranca el contexto Spring COMPLETO (grafo de beans de BeanConfiguration + esquema
 * Liquibase activado desde aquí, aunque los changelogs vivan en persistence-jdbc, §9.2).
 * Aquí, no en infra, porque el cableado transaccional lo pone bootstrap — mockear la BD
 * dejaría fuera precisamente lo que estos tests validan (locks, mismo-commit, @Version).
 * Sin @SpringBootTest para tests de dominio: eso sería un IT disfrazado.
 *
 * Los contenedores se declaran static y NO con @Container: se comparten entre todas las
 * subclases (arranque una sola vez, muy caro si no) y se paran con el JVM. El esquema se
 * recrea limpio por clase con Liquibase; cada test siembra lo suyo.
 *
 * Tag "it": permite excluir estos tests cuando Docker no está disponible
 * (mvn test -DexcludedGroups=it), dejando la suite de dominio verde igualmente.
 */
@SpringBootTest
@ActiveProfiles("test")
@Testcontainers
@Tag("it")
public abstract class AbstractIntegrationTest {

    static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>(DockerImageName.parse("postgres:16-alpine"))
                    .withDatabaseName("orderdb_test")
                    .withUsername("arqui_owner")
                    .withPassword("arqui_password");

    static final ConfluentKafkaContainer KAFKA =
            new ConfluentKafkaContainer(DockerImageName.parse("confluentinc/cp-kafka:7.6.0"));

    static final GenericContainer<?> REDIS =
            new GenericContainer<>(DockerImageName.parse("redis:7-alpine")).withExposedPorts(6379);

    static {
        // Arranque en paralelo, una sola vez para toda la suite de IT.
        POSTGRES.start();
        KAFKA.start();
        REDIS.start();
    }

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);

        registry.add("spring.kafka.bootstrap-servers", KAFKA::getBootstrapServers);

        registry.add("spring.data.redis.host", REDIS::getHost);
        registry.add("spring.data.redis.port", () -> REDIS.getMappedPort(6379));
    }
}
