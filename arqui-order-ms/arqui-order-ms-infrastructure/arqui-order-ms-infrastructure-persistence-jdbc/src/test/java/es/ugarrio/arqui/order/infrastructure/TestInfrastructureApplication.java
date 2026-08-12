package es.ugarrio.arqui.order.infrastructure;

import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * @SpringBootConfiguration de apoyo para los slice tests (@DataJdbcTest) del módulo:
 * infrastructure no tiene main real — el composition root es bootstrap.
 */
@SpringBootApplication
public class TestInfrastructureApplication {
}
