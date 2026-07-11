package com.arqui.order.infrastructure.persistence.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.data.jdbc.repository.config.EnableJdbcRepositories;

/**
 * Activa el scan de repositorios Spring Data JDBC del módulo infrastructure.
 * El DataSource lo autoconfigura Boot desde spring.datasource.* (perfiles en boot).
 */
@Configuration
@EnableJdbcRepositories(basePackages = {
        "com.arqui.order.infrastructure.persistence.repository",
        "com.arqui.order.infrastructure.payment.persistence"  // repo del módulo payment (frontera I-18)
})
public class PersistenceConfig {
}
