package es.ugarrio.arqui.user.infrastructure.persistence;

import es.ugarrio.arqui.user.domain.model.UserStatus;
import es.ugarrio.arqui.user.infrastructure.persistence.entity.UserJpaEntity;
import es.ugarrio.arqui.user.infrastructure.persistence.repository.JpaUserRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.dao.OptimisticLockingFailureException;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * D-2: prueba que el {@code @Version} de {@link UserJpaEntity} detecta de verdad una edición
 * concurrente — el escenario "dos administradores editando permisos a la vez y uno de los
 * cambios desaparece" que describía la deuda. Ejercita {@link JpaUserRepository} directamente
 * (el mecanismo del que depende {@code UserPersistenceAdapter.save()} vía {@code saveAndFlush}),
 * contra el mismo Postgres real que {@link LiquibaseMigrationsIntegrationTest}.
 *
 * Las "lecturas de administrador" se construyen como POJOs independientes desde cero —NUNCA
 * gestionados por Hibernate hasta el momento de guardarlos— en vez de reutilizar una entidad
 * cargada con {@code findById}. Es deliberado: dos entidades cargadas dentro del MISMO
 * {@link TestEntityManager} (una sola transacción de test) pueden acabar compartiendo estado
 * gestionado por Hibernate aunque sean objetos Java distintos, lo que enmascararía el conflicto
 * en vez de reproducirlo. Dos POJOs sueltos con la misma versión leída, cada uno guardado con
 * {@code saveAndFlush} (que hace {@code merge()} al no ser {@code isNew}), es además más fiel a
 * la realidad: dos peticiones HTTP nunca comparten ni objeto ni persistence context.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers(disabledWithoutDocker = true)
@DisplayName("Control de concurrencia optimista de users (D-2)")
class UserOptimisticLockingIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine")
            .waitingFor(Wait.forListeningPort());

    @Autowired
    JpaUserRepository jpaUserRepository;

    @Autowired
    TestEntityManager entityManager;

    private static UserJpaEntity aUser(String email) {
        var user = new UserJpaEntity();
        // Sin @GeneratedValue: el id lo asigna el dominio (UUIDv7), nunca la BD.
        user.setId(UUID.randomUUID());
        user.setFirstName("Ana");
        user.setLastName("Admin");
        user.setEmail(email);
        user.setPasswordHash("hash-irrelevante-para-este-test");
        user.setStatus(UserStatus.ACTIVE);
        return user;
    }

    /** Copia como POJO suelto: representa lo que "otro admin" leyó, sin compartir nada con el original. */
    private static UserJpaEntity copyAsUnmanagedSnapshot(UserJpaEntity source) {
        var copy = new UserJpaEntity();
        copy.setId(source.getId());
        copy.setFirstName(source.getFirstName());
        copy.setLastName(source.getLastName());
        copy.setEmail(source.getEmail());
        copy.setAddressStreet(source.getAddressStreet());
        copy.setAddressCity(source.getAddressCity());
        copy.setAddressZipCode(source.getAddressZipCode());
        copy.setAddressCountry(source.getAddressCountry());
        copy.setPasswordHash(source.getPasswordHash());
        copy.setStatus(source.getStatus());
        copy.setVersion(source.getVersion());
        return copy;
    }

    @Test
    @DisplayName("el segundo save desde la MISMA versión leída lanza OptimisticLockingFailureException, "
            + "y el primer cambio no se pierde")
    void secondSaveFromStaleVersionFailsAndFirstChangeSurvives() {
        UUID id = jpaUserRepository.saveAndFlush(aUser("concurrencia@arqui.test")).getId();
        entityManager.clear();

        // Administrador 1 abre la ficha (version 0)…
        UserJpaEntity admin1View = jpaUserRepository.findById(id).orElseThrow();
        // …y administrador 2 la abre también, con la MISMA versión — snapshot independiente,
        // no la misma entidad gestionada: cada admin trabaja con su propia copia de los datos.
        UserJpaEntity admin2View = copyAsUnmanagedSnapshot(admin1View);
        entityManager.clear();

        admin1View.setFirstName("Cambiado por Admin1");
        jpaUserRepository.saveAndFlush(admin1View);
        entityManager.clear();

        // Sin @Version esto pasaría en silencio y pisaría el cambio de admin1. Con @Version,
        // el UPDATE lleva "WHERE id = ? AND version = 0" y no encuentra fila que actualizar.
        admin2View.setLastName("Cambiado por Admin2");
        assertThatThrownBy(() -> jpaUserRepository.saveAndFlush(admin2View))
                .isInstanceOf(OptimisticLockingFailureException.class);

        entityManager.clear();
        UserJpaEntity afterConflict = jpaUserRepository.findById(id).orElseThrow();
        assertThat(afterConflict.getFirstName())
                .as("el cambio de admin1, que sí guardó con la versión correcta, se conserva")
                .isEqualTo("Cambiado por Admin1");
        assertThat(afterConflict.getLastName())
                .as("el cambio de admin2, cuyo save falló, NUNCA llegó a aplicarse")
                .isEqualTo("Admin");
        assertThat(afterConflict.getVersion())
                .as("el UPDATE que sí tuvo éxito incrementó la versión una sola vez")
                .isEqualTo(1L);
    }
}
