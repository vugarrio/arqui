package com.arqui.product.infrastructure.messaging.outbox;

import com.arqui.product.domain.model.DigitalAssetRef;
import com.arqui.product.domain.model.MasterdataRefs;
import com.arqui.product.domain.model.MasterdataVerification;
import com.arqui.product.domain.model.Money;
import com.arqui.product.domain.model.Product;
import com.arqui.product.domain.model.ProductType;
import com.arqui.product.domain.model.Sku;
import com.arqui.product.infrastructure.persistence.adapter.JdbcProductRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jdbc.test.autoconfigure.DataJdbcTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.math.BigDecimal;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * La garantía central del patrón Outbox: la fila de outbox se escribe en LA MISMA
 * transacción que el save del agregado — commit conjunto o nada. Transacciones
 * gestionadas a mano (NOT_SUPPORTED en el test) para observar el efecto real del commit.
 */
@DataJdbcTest
@Import({JdbcProductRepository.class, OutboxProductEventPublisher.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers(disabledWithoutDocker = true)
class OutboxTransactionIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16-alpine")
            .waitingFor(Wait.forListeningPort());

    @Autowired
    JdbcProductRepository repository;

    @Autowired
    OutboxProductEventPublisher publisher;

    @Autowired
    PlatformTransactionManager transactionManager;

    @Autowired
    NamedParameterJdbcTemplate jdbcTemplate;

    private static final Instant NOW = Instant.parse("2026-07-06T10:00:00Z");

    @AfterEach
    void cleanUp() {
        jdbcTemplate.getJdbcTemplate().update("DELETE FROM outbox");
        jdbcTemplate.getJdbcTemplate().update("DELETE FROM product_price_history");
        jdbcTemplate.getJdbcTemplate().update("DELETE FROM product");
    }

    @Test
    void aggregateAndOutboxRowCommitTogether() {
        var product = draft("OUTB-001");
        product.publish(MasterdataVerification.allKnown(), NOW);

        new TransactionTemplate(transactionManager).executeWithoutResult(_ -> {
            var events = product.pullDomainEvents();
            repository.save(product);
            publisher.publish(events); // misma tx que el save: la garantía que aquí se prueba
        });

        assertThat(countProducts()).isEqualTo(1);
        assertThat(countOutbox()).isEqualTo(1);
        var row = jdbcTemplate.queryForMap("""
                SELECT aggregate_type, aggregate_id, event_type, event_schema_version,
                       payload::text AS payload, published_at
                FROM outbox""", new MapSqlParameterSource());
        assertThat(row.get("aggregate_type")).isEqualTo("Product");
        assertThat(row.get("aggregate_id")).isEqualTo(product.id().value());
        assertThat(row.get("event_type")).isEqualTo("ProductPublished");
        assertThat(row.get("event_schema_version")).isEqualTo(1);
        assertThat(row.get("published_at")).isNull(); // pendiente: lo marca el relay tras el ack
        assertThat((String) row.get("payload")).contains("\"sku\": \"OUTB-001\"");
    }

    @Test
    void rollbackLeavesNeitherAggregateNorOutboxRow() {
        var product = draft("OUTB-002");
        product.publish(MasterdataVerification.allKnown(), NOW);

        var template = new TransactionTemplate(transactionManager);
        assertThatThrownBy(() -> template.executeWithoutResult(_ -> {
            var events = product.pullDomainEvents();
            repository.save(product);
            publisher.publish(events);
            throw new IllegalStateException("fallo simulado tras escribir agregado + outbox");
        })).isInstanceOf(IllegalStateException.class);

        assertThat(countProducts()).isZero();
        assertThat(countOutbox()).isZero();
    }

    // ------------------------------------------------------------------ helpers

    private long countProducts() {
        return jdbcTemplate.getJdbcTemplate().queryForObject("SELECT count(*) FROM product", Long.class);
    }

    private long countOutbox() {
        return jdbcTemplate.getJdbcTemplate().queryForObject("SELECT count(*) FROM outbox", Long.class);
    }

    private static Product draft(String sku) {
        return Product.createDraft(Sku.of(sku), "Manual premium", ProductType.DIGITAL,
                "Guía definitiva", new MasterdataRefs("cat-001", "brand-001", "iva-general"),
                "https://cdn.arqui.local/img.jpg", new DigitalAssetRef("asset://downloads/manual.pdf"),
                Money.of(new BigDecimal("19.99"), "EUR"), "admin@arqui.com", NOW);
    }
}
