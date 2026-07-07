package com.arqui.product.infrastructure;

import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;

import java.time.Clock;

/**
 * @SpringBootConfiguration de apoyo para los slice tests (@DataJdbcTest) del módulo:
 * infrastructure no tiene main real (el composition root es boot). Aporta el Clock que
 * boot declara en producción (BeanConfiguration).
 */
@SpringBootApplication
public class TestInfrastructureApplication {

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }
}
