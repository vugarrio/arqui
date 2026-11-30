package es.ugarrio.arqui.product.infrastructure.persistence.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.data.jdbc.repository.config.EnableJdbcRepositories;

/**
 * Activa el scan de repositorios Spring Data JDBC del módulo infrastructure.
 * El DataSource lo autoconfigura Boot desde spring.datasource.* (perfiles en bootstrap).
 */
@Configuration
@EnableJdbcRepositories(basePackages = "es.ugarrio.arqui.product.infrastructure.persistence.repository")
public class PersistenceConfig {
}
