package es.ugarrio.arqui.billing.infrastructure.persistence.adapter;

import es.ugarrio.arqui.billing.domain.model.DiscountSnapshot;
import es.ugarrio.arqui.billing.domain.model.Invoice;
import es.ugarrio.arqui.billing.domain.model.InvoiceId;
import es.ugarrio.arqui.billing.domain.model.InvoiceLine;
import es.ugarrio.arqui.billing.domain.model.InvoiceNumber;
import es.ugarrio.arqui.billing.domain.model.Money;
import es.ugarrio.arqui.billing.domain.model.SellerSnapshot;
import es.ugarrio.arqui.billing.domain.model.TaxLine;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jdbc.test.autoconfigure.DataJdbcTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DuplicateKeyException;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Integración del adapter JDBC contra PostgreSQL real (Testcontainers): roundtrip del
 * agregado completo (líneas ordenadas, desglose de IVA, descuento, emisor), consulta por
 * pedido, unicidad de order_id (I-2) y paginación por emisión descendente.
 * Cada test corre en una transacción con rollback (@DataJdbcTest).
 */
@DataJdbcTest
@Import(JdbcInvoiceRepository.class)
@Testcontainers(disabledWithoutDocker = true)
class JdbcInvoiceRepositoryIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16-alpine")
            // El puerto mapeado tarda en abrirse con Rancher Desktop: esperar al log del
            // servidor no basta, hay que esperar al puerto del HOST o Liquibase arranca antes.
            .waitingFor(Wait.forListeningPort());

    @Autowired
    JdbcInvoiceRepository repository;

    private static final Instant ISSUED = Instant.parse("2026-07-12T10:15:35Z");
    private static final Instant PAID = Instant.parse("2026-07-12T10:15:30Z");

    private static Money eur(String amount) {
        return Money.of(new BigDecimal(amount), "EUR");
    }

    private static Invoice invoice(long number, UUID orderId, Instant issuedAt, DiscountSnapshot discount) {
        return Invoice.issue(
                InvoiceId.generate(), new InvoiceNumber("F2026", number), orderId, UUID.randomUUID(),
                issuedAt, PAID, eur("121.00"), eur("21.00"),
                List.of(
                        new InvoiceLine(UUID.randomUUID(), "SKU-A", "Producto A", 2, eur("40.00")),
                        new InvoiceLine(UUID.randomUUID(), "SKU-B", "Producto B", 1, eur("20.00"))),
                List.of(
                        new TaxLine(new BigDecimal("21.00"), eur("80.00"), eur("16.80")),
                        new TaxLine(new BigDecimal("10.00"), eur("20.00"), eur("2.00"))),
                discount, new SellerSnapshot("Arqui Tienda Demo S.L.", "B00000000", "Calle Falsa 123"));
    }

    @Test
    void roundtripDelAgregadoCompletoConDescuento() {
        var discount = new DiscountSnapshot("VERANO10", DiscountSnapshot.Type.PERCENT,
                new BigDecimal("10.00"), eur("12.10"));
        var saved = repository.save(invoice(1, UUID.randomUUID(), ISSUED, discount));

        var found = repository.findById(saved.id()).orElseThrow();

        assertThat(found.number().formatted()).isEqualTo("F2026-000001");
        assertThat(found.orderId()).isEqualTo(saved.orderId());
        assertThat(found.issuedAt()).isEqualTo(ISSUED);
        assertThat(found.paidAt()).isEqualTo(PAID);
        assertThat(found.total()).isEqualTo(eur("121.00"));
        // Las líneas conservan el orden del evento (keyColumn line_no)
        assertThat(found.lines()).extracting(InvoiceLine::sku).containsExactly("SKU-A", "SKU-B");
        // El desglose sale ordenado por tipo (el Set no conserva orden; el mapper reordena)
        assertThat(found.taxBreakdown()).extracting(TaxLine::ratePct)
                .containsExactly(new BigDecimal("10.00"), new BigDecimal("21.00"));
        assertThat(found.discount().orElseThrow().code()).isEqualTo("VERANO10");
        assertThat(found.seller().legalName()).isEqualTo("Arqui Tienda Demo S.L.");
    }

    @Test
    void roundtripSinDescuentoDejaElOpcionalVacio() {
        var saved = repository.save(invoice(2, UUID.randomUUID(), ISSUED, null));

        assertThat(repository.findById(saved.id()).orElseThrow().discount()).isEmpty();
    }

    @Test
    void encuentraPorPedidoYExiste() {
        var orderId = UUID.randomUUID();
        repository.save(invoice(3, orderId, ISSUED, null));

        assertThat(repository.findByOrderId(orderId)).isPresent();
        assertThat(repository.existsByOrderId(orderId)).isTrue();
        assertThat(repository.existsByOrderId(UUID.randomUUID())).isFalse();
    }

    @Test
    void rechazaSegundaFacturaDelMismoPedido() {
        var orderId = UUID.randomUUID();
        repository.save(invoice(4, orderId, ISSUED, null));

        // I-2 a nivel BD (uq_invoice_order): la defensa del use case tiene cinturón
        assertThatThrownBy(() -> repository.save(invoice(5, orderId, ISSUED, null)))
                .isInstanceOf(DuplicateKeyException.class);
    }

    @Test
    void paginaPorEmisionDescendente() {
        repository.save(invoice(6, UUID.randomUUID(), ISSUED.plusSeconds(10), null));
        repository.save(invoice(7, UUID.randomUUID(), ISSUED.plusSeconds(30), null));
        repository.save(invoice(8, UUID.randomUUID(), ISSUED.plusSeconds(20), null));

        var page = repository.findPage(0, 2);

        assertThat(page).extracting(i -> i.number().number()).containsExactly(7L, 8L);
        assertThat(repository.count()).isEqualTo(3);
    }
}
