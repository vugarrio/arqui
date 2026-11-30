package es.ugarrio.arqui.notification.persistence.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.data.jdbc.repository.config.EnableJdbcRepositories;

/**
 * Configuracion de Spring Data JDBC.
 *
 * El DataSource lo autoconfigura Spring Boot via las propiedades
 * spring.datasource.* de application.yml (Hikari pool).
 *
 * Esta clase existe solo para activar el scan de repositorios JDBC
 * en el package correcto del modulo de persistencia, evitando que
 * el ComponentScan del bootstrap intente gestionar repositorios fuera del
 * contexto esperado.
 */
@Configuration
@EnableJdbcRepositories(basePackages = "es.ugarrio.arqui.notification.persistence.repository")
public class PersistenceConfig {
}
