package es.ugarrio.arqui.order.bootstrap.it;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;

/** Smoke: el contexto completo arranca y Liquibase creó el esquema real en el Postgres del contenedor. */
class ContextLoadsIT extends AbstractIntegrationTest {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void elEsquemaLiquibaseSeAplicoEnPostgres() {
        Integer tables = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM information_schema.tables WHERE table_schema = 'public' "
                        + "AND table_name IN ('orders','order_line','stock_item','stock_reservation',"
                        + "'stock_movement','product_replica','md_tax_rate','pay_payment_intent',"
                        + "'pay_payment_event','outbox','processed_events')",
                Integer.class);
        assertThat(tables).isEqualTo(11);
    }
}
