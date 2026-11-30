package es.ugarrio.arqui.billing.application.query.usecase;

import es.ugarrio.arqui.billing.application.port.in.GetInvoiceUseCase;
import es.ugarrio.arqui.billing.application.port.in.Requester;
import es.ugarrio.arqui.billing.application.port.out.InvoicePdfRenderer;
import es.ugarrio.arqui.billing.application.port.out.InvoiceRepository;
import es.ugarrio.arqui.billing.domain.exception.InvoiceNotFoundException;
import es.ugarrio.arqui.billing.domain.model.Invoice;
import es.ugarrio.arqui.billing.domain.model.InvoiceId;
import es.ugarrio.arqui.billing.domain.model.InvoiceLine;
import es.ugarrio.arqui.billing.domain.model.InvoiceNumber;
import es.ugarrio.arqui.billing.domain.model.Money;
import es.ugarrio.arqui.billing.domain.model.SellerSnapshot;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class QueryUseCasesTest {

    private static final UUID OWNER = UUID.randomUUID();
    private static final UUID STRANGER = UUID.randomUUID();
    private static final Requester OWNER_REQ = new Requester(OWNER, false);
    private static final Requester STRANGER_REQ = new Requester(STRANGER, false);
    private static final Requester MANAGER_REQ = new Requester(UUID.randomUUID(), true);

    private InvoiceRepository repository;
    private Invoice invoice;

    @BeforeEach
    void setUp() {
        repository = mock(InvoiceRepository.class);
        invoice = Invoice.reconstitute(
                InvoiceId.generate(), new InvoiceNumber("F2026", 7), UUID.randomUUID(), OWNER,
                Instant.parse("2026-07-12T10:15:35Z"), Instant.parse("2026-07-12T10:15:30Z"),
                Money.of(new BigDecimal("121.00"), "EUR"), Money.of(new BigDecimal("21.00"), "EUR"),
                List.of(new InvoiceLine(UUID.randomUUID(), "SKU-1", "Producto", 1,
                        Money.of(new BigDecimal("100.00"), "EUR"))),
                List.of(), null,
                new SellerSnapshot("Arqui Tienda Demo S.L.", "B00000000", "Calle Falsa 123"));
    }

    @Nested
    class Visibilidad {

        @Test
        void elDuenoVeSuFactura() {
            when(repository.findById(invoice.id())).thenReturn(Optional.of(invoice));
            var useCase = new GetInvoiceUseCaseImpl(repository);

            assertThat(useCase.byId(invoice.id(), OWNER_REQ)).isSameAs(invoice);
        }

        @Test
        void elGestorVeCualquierFactura() {
            when(repository.findById(invoice.id())).thenReturn(Optional.of(invoice));
            var useCase = new GetInvoiceUseCaseImpl(repository);

            assertThat(useCase.byId(invoice.id(), MANAGER_REQ)).isSameAs(invoice);
        }

        @Test
        void laFacturaAjenaRespondeComoInexistente() {
            // design.md §6: dueño ajeno → 404, no 403 — no se filtra existencia
            when(repository.findById(invoice.id())).thenReturn(Optional.of(invoice));
            var useCase = new GetInvoiceUseCaseImpl(repository);

            assertThatThrownBy(() -> useCase.byId(invoice.id(), STRANGER_REQ))
                    .isInstanceOf(InvoiceNotFoundException.class);
        }

        @Test
        void porPedidoAplicaLaMismaVisibilidad() {
            when(repository.findByOrderId(invoice.orderId())).thenReturn(Optional.of(invoice));
            var useCase = new GetInvoiceUseCaseImpl(repository);

            assertThat(useCase.byOrderId(invoice.orderId(), OWNER_REQ)).isSameAs(invoice);
            assertThatThrownBy(() -> useCase.byOrderId(invoice.orderId(), STRANGER_REQ))
                    .isInstanceOf(InvoiceNotFoundException.class);
        }

        @Test
        void facturaInexistenteLanzaNotFound() {
            when(repository.findByOrderId(invoice.orderId())).thenReturn(Optional.empty());
            var useCase = new GetInvoiceUseCaseImpl(repository);

            assertThatThrownBy(() -> useCase.byOrderId(invoice.orderId(), MANAGER_REQ))
                    .isInstanceOf(InvoiceNotFoundException.class);
        }
    }

    @Nested
    class RenderPdf {

        @Test
        void nombraElFicheroConElNumeroCompletoYDelegaElRender() {
            GetInvoiceUseCase getInvoice = mock(GetInvoiceUseCase.class);
            InvoicePdfRenderer renderer = mock(InvoicePdfRenderer.class);
            when(getInvoice.byId(invoice.id(), OWNER_REQ)).thenReturn(invoice);
            when(renderer.render(invoice)).thenReturn(new byte[]{1, 2, 3});
            var useCase = new RenderInvoicePdfUseCaseImpl(getInvoice, renderer);

            var pdf = useCase.render(invoice.id(), OWNER_REQ);

            assertThat(pdf.filename()).isEqualTo("F2026-000007.pdf");
            assertThat(pdf.content()).containsExactly(1, 2, 3);
        }
    }

    @Nested
    class Listado {

        @Test
        void paginaConTotalesCalculados() {
            when(repository.count()).thenReturn(41L);
            when(repository.findPage(1, 20)).thenReturn(List.of(invoice));
            var useCase = new ListInvoicesUseCaseImpl(repository);

            var page = useCase.list(1, 20);

            assertThat(page.content()).containsExactly(invoice);
            assertThat(page.totalElements()).isEqualTo(41);
            assertThat(page.totalPages()).isEqualTo(3);
        }

        @Test
        void normalizaPaginaYTamanoFueraDeRango() {
            when(repository.count()).thenReturn(0L);
            when(repository.findPage(0, 100)).thenReturn(List.of());
            var useCase = new ListInvoicesUseCaseImpl(repository);

            var page = useCase.list(-3, 999);

            assertThat(page.page()).isZero();
            assertThat(page.size()).isEqualTo(100);
            assertThat(page.totalPages()).isZero();
        }
    }
}
