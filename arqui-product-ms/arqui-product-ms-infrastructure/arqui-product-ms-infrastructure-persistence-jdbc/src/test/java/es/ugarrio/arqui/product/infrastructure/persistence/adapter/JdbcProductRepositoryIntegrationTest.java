package es.ugarrio.arqui.product.infrastructure.persistence.adapter;

import es.ugarrio.arqui.product.application.product.command.ProductSearchCriteria;
import es.ugarrio.arqui.product.domain.model.DigitalAssetRef;
import es.ugarrio.arqui.product.domain.model.MasterdataRefs;
import es.ugarrio.arqui.product.domain.model.MasterdataVerification;
import es.ugarrio.arqui.product.domain.model.Money;
import es.ugarrio.arqui.product.domain.model.Product;
import es.ugarrio.arqui.product.domain.model.ProductStatus;
import es.ugarrio.arqui.product.domain.model.ProductType;
import es.ugarrio.arqui.product.domain.model.Sku;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jdbc.test.autoconfigure.DataJdbcTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.dao.OptimisticLockingFailureException;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Integración del adapter JDBC contra PostgreSQL real (Testcontainers): roundtrip del
 * agregado completo, historial anidado, optimistic locking (@Version) y búsqueda paginada.
 * Cada test corre en una transacción con rollback (@DataJdbcTest).
 */
@DataJdbcTest
@Import({JdbcProductRepository.class, JdbcMasterdataReplicaRepository.class})
@Testcontainers(disabledWithoutDocker = true)
class JdbcProductRepositoryIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16-alpine")
            // El puerto mapeado tarda en abrirse con Rancher Desktop: esperar al log del
            // servidor no basta, hay que esperar al puerto del HOST o Liquibase arranca antes.
            .waitingFor(Wait.forListeningPort());

    @Autowired
    JdbcProductRepository repository;

    @Autowired
    JdbcMasterdataReplicaRepository masterdataRepository;

    private static final Instant NOW = Instant.parse("2026-07-06T10:00:00Z");

    @Test
    void saveAndFindByIdRoundtripsTheWholeAggregate() {
        var draft = digitalDraft("TECL-MEC-001");
        var saved = repository.save(draft);

        var found = repository.findById(saved.id()).orElseThrow();

        assertThat(found.sku().value()).isEqualTo("TECL-MEC-001");
        assertThat(found.name()).isEqualTo("Teclado mecánico 75%");
        assertThat(found.type()).isEqualTo(ProductType.DIGITAL);
        assertThat(found.status()).isInstanceOf(ProductStatus.Draft.class);
        assertThat(found.digitalAssetRef().value()).isEqualTo("asset://downloads/manual.pdf");
        assertThat(found.currentPrice()).isEqualTo(Money.of(new BigDecimal("89.99"), "EUR"));
        assertThat(found.priceHistory()).hasSize(1);
        assertThat(found.priceHistory().getFirst().isCurrent()).isTrue();
        assertThat(found.version()).isEqualTo(saved.version());
    }

    @Test
    void changePriceKeepsTheHistoryOrderedAndGapless() {
        var saved = repository.save(digitalDraft("TECL-MEC-002"));

        var loaded = repository.findById(saved.id()).orElseThrow();
        var changeInstant = NOW.plus(1, ChronoUnit.DAYS);
        loaded.changePrice(Money.of(new BigDecimal("79.99"), "EUR"), "Rebajas", "admin", changeInstant);
        repository.save(loaded);

        var found = repository.findById(saved.id()).orElseThrow();
        assertThat(found.priceHistory()).hasSize(2);
        var first = found.priceHistory().get(0);
        var second = found.priceHistory().get(1);
        // I-7: la vigencia anterior se cierra en el MISMO instante en que abre la nueva
        assertThat(first.validTo()).isEqualTo(second.validFrom());
        assertThat(second.isCurrent()).isTrue();
        assertThat(found.currentPrice()).isEqualTo(Money.of(new BigDecimal("79.99"), "EUR"));
    }

    @Test
    void staleAggregateLosesWithOptimisticLocking() {
        var saved = repository.save(digitalDraft("TECL-MEC-003"));

        var winner = repository.findById(saved.id()).orElseThrow();
        var loser = repository.findById(saved.id()).orElseThrow();

        winner.changePrice(Money.of(new BigDecimal("99.99"), "EUR"), "Subida", "admin", NOW.plusSeconds(60));
        repository.save(winner);

        loser.changePrice(Money.of(new BigDecimal("59.99"), "EUR"), "Bajada", "admin", NOW.plusSeconds(120));
        assertThatThrownBy(() -> repository.save(loser))
                .isInstanceOf(OptimisticLockingFailureException.class);
    }

    @Test
    void findBySkuAndExistsBySku() {
        repository.save(digitalDraft("TECL-MEC-004"));

        assertThat(repository.findBySku(Sku.of("TECL-MEC-004"))).isPresent();
        assertThat(repository.existsBySku(Sku.of("TECL-MEC-004"))).isTrue();
        assertThat(repository.findBySku(Sku.of("NO-EXISTE"))).isEmpty();
        assertThat(repository.existsBySku(Sku.of("NO-EXISTE"))).isFalse();
    }

    @Test
    void searchFiltersByStatusCategoryAndTextWithPagination() {
        var keyboard = physicalDraft("SRCH-001", "Teclado mecánico", "cat-001");
        var published = physicalDraft("SRCH-002", "Auriculares inalámbricos", "cat-002");
        published.publish(MasterdataVerification.allKnown(), NOW);
        var mouse = physicalDraft("SRCH-003", "Ratón vertical", "cat-001");
        repository.save(keyboard);
        repository.save(published);
        repository.save(mouse);

        var byStatus = repository.search(new ProductSearchCriteria(null, null,
                ProductSearchCriteria.StatusFilter.PUBLISHED, 0, 20));
        assertThat(byStatus.content()).extracting(p -> p.sku().value()).containsExactly("SRCH-002");

        var byCategory = repository.search(new ProductSearchCriteria(null, "cat-001", null, 0, 20));
        assertThat(byCategory.content()).extracting(p -> p.sku().value())
                .containsExactlyInAnyOrder("SRCH-001", "SRCH-003");

        var byText = repository.search(new ProductSearchCriteria("teclado", null, null, 0, 20));
        assertThat(byText.content()).extracting(p -> p.sku().value()).containsExactly("SRCH-001");

        var page0 = repository.search(new ProductSearchCriteria(null, null, null, 0, 2));
        assertThat(page0.content()).hasSize(2);
        assertThat(page0.totalElements()).isEqualTo(3);
        assertThat(page0.totalPages()).isEqualTo(2);
        var page1 = repository.search(new ProductSearchCriteria(null, null, null, 1, 2));
        assertThat(page1.content()).hasSize(1);
    }

    @Test
    void masterdataReplicaVerifiesEachReferenceIndependently() {
        var allKnown = masterdataRepository.verify(new MasterdataRefs("cat-001", "brand-001", "iva-general"));
        assertThat(allKnown.allResolved()).isTrue();

        var partial = masterdataRepository.verify(new MasterdataRefs("cat-999", "brand-001", "iva-general"));
        assertThat(partial.categoryKnown()).isFalse();
        assertThat(partial.brandKnown()).isTrue();
        assertThat(partial.taxRateKnown()).isTrue();
        assertThat(partial.unknownRefs()).hasSize(1);
    }

    // ------------------------------------------------------------------ helpers

    private static Product digitalDraft(String sku) {
        return Product.createDraft(Sku.of(sku), "Teclado mecánico 75%", ProductType.DIGITAL,
                "Teclado compacto", new MasterdataRefs("cat-001", "brand-001", "iva-general"),
                "https://cdn.arqui.local/img.jpg", new DigitalAssetRef("asset://downloads/manual.pdf"),
                Money.of(new BigDecimal("89.99"), "EUR"), "admin@arqui.com", NOW);
    }

    private static Product physicalDraft(String sku, String name, String categoryId) {
        return Product.createDraft(Sku.of(sku), name, ProductType.PHYSICAL,
                "Descripción de " + name, new MasterdataRefs(categoryId, "brand-001", "iva-general"),
                "https://cdn.arqui.local/img.jpg", null,
                Money.of(new BigDecimal("49.99"), "EUR"), "admin@arqui.com", NOW);
    }
}
