package com.empresa.user.infrastructure;

import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * @SpringBootConfiguration de apoyo para los slice tests (@DataJpaTest) del módulo:
 * infrastructure no tiene main real — el composition root es boot.
 */
@SpringBootApplication
public class TestInfrastructureApplication {
}
