package es.ugarrio.arqui.order.infrastructure.persistence.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.data.jdbc.repository.config.EnableJdbcRepositories;

/**
 * Activa el scan de repositorios Spring Data JDBC del módulo de persistencia.
 * Un sub-paquete por dominio ({@code order}, {@code stock}, {@code payment}, {@code promotion},
 * {@code replica}, {@code event}); el scan cubre todos con un solo patrón, y los sub-paquetes
 * {@code payment} y {@code promotion} son además lo que mantiene verdes I-18 e I-25.
 * El DataSource lo autoconfigura Boot desde spring.datasource.* (perfiles en bootstrap).
 */
@Configuration
@EnableJdbcRepositories(basePackages = "es.ugarrio.arqui.order.infrastructure.persistence")
public class PersistenceConfig {
}
