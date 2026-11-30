package es.ugarrio.arqui.billing.application.invoicing.usecase;

import es.ugarrio.arqui.billing.application.invoicing.command.IssueInvoiceCommand;
import es.ugarrio.arqui.billing.application.port.in.IssueInvoiceUseCase.Result;
import es.ugarrio.arqui.billing.application.port.out.InvoiceNumberSequence;
import es.ugarrio.arqui.billing.application.port.out.InvoiceRepository;
import es.ugarrio.arqui.billing.application.port.out.ProcessedEventRepository;
import es.ugarrio.arqui.billing.application.port.out.SellerInfoProvider;
import es.ugarrio.arqui.billing.domain.model.DiscountSnapshot;
import es.ugarrio.arqui.billing.domain.model.Invoice;
import es.ugarrio.arqui.billing.domain.model.InvoiceLine;
import es.ugarrio.arqui.billing.domain.model.Money;
import es.ugarrio.arqui.billing.domain.model.SellerSnapshot;
import es.ugarrio.arqui.billing.domain.model.TaxLine;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class IssueInvoiceUseCaseImplTest {

    private static final UUID EVENT_ID = UUID.randomUUID();
    private static final UUID ORDER_ID = UUID.randomUUID();
    private static final UUID USER_ID = UUID.randomUUID();
    // 2026-07-12 UTC → año 2026 también en Europe/Madrid: serie F2026
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-07-12T10:15:35Z"), ZoneOffset.UTC);

    private InvoiceRepository invoiceRepository;
    private InvoiceNumberSequence numberSequence;
    private ProcessedEventRepository processedEvents;
    private SellerInfoProvider sellerInfoProvider;
    private IssueInvoiceUseCaseImpl useCase;

    @BeforeEach
    void setUp() {
        invoiceRepository = mock(InvoiceRepository.class);
        numberSequence = mock(InvoiceNumberSequence.class);
        processedEvents = mock(ProcessedEventRepository.class);
        sellerInfoProvider = mock(SellerInfoProvider.class);
        useCase = new IssueInvoiceUseCaseImpl(
                invoiceRepository, numberSequence, processedEvents, sellerInfoProvider, CLOCK);
    }

    private static Money eur(String amount) {
        return Money.of(new BigDecimal(amount), "EUR");
    }

    private static IssueInvoiceCommand command(DiscountSnapshot discount) {
        return new IssueInvoiceCommand(
                EVENT_ID, ORDER_ID, USER_ID, Instant.parse("2026-07-12T10:15:30Z"),
                eur("121.00"), eur("21.00"),
                List.of(new TaxLine(new BigDecimal("21"), eur("100.00"), eur("21.00"))),
                discount,
                List.of(new InvoiceLine(UUID.randomUUID(), "SKU-1", "Producto 1", 1, eur("100.00"))));
    }

    @Test
    void emiteFacturaConSerieDelAnioNumeroDeLaSecuenciaYEmisorCongelado() {
        when(processedEvents.alreadyProcessed(EVENT_ID)).thenReturn(false);
        when(invoiceRepository.existsByOrderId(ORDER_ID)).thenReturn(false);
        when(numberSequence.next("F2026")).thenReturn(42L);
        when(sellerInfoProvider.current())
                .thenReturn(new SellerSnapshot("Arqui Tienda Demo S.L.", "B00000000", "Calle Falsa 123"));

        Result result = useCase.execute(command(null));

        assertThat(result).isEqualTo(Result.ISSUED);
        ArgumentCaptor<Invoice> saved = ArgumentCaptor.forClass(Invoice.class);
        verify(invoiceRepository).save(saved.capture());
        Invoice invoice = saved.getValue();
        assertThat(invoice.number().formatted()).isEqualTo("F2026-000042");
        assertThat(invoice.orderId()).isEqualTo(ORDER_ID);
        assertThat(invoice.issuedAt()).isEqualTo(CLOCK.instant());
        assertThat(invoice.paidAt()).isEqualTo(Instant.parse("2026-07-12T10:15:30Z"));
        assertThat(invoice.seller().taxId()).isEqualTo("B00000000");
        verify(processedEvents).markProcessed(EVENT_ID);
    }

    @Test
    void copiaElDescuentoDelEventoV2() {
        when(numberSequence.next("F2026")).thenReturn(1L);
        when(sellerInfoProvider.current())
                .thenReturn(new SellerSnapshot("Arqui Tienda Demo S.L.", "B00000000", "Calle Falsa 123"));
        var discount = new DiscountSnapshot("VERANO10", DiscountSnapshot.Type.PERCENT,
                new BigDecimal("10"), eur("12.10"));

        useCase.execute(command(discount));

        ArgumentCaptor<Invoice> saved = ArgumentCaptor.forClass(Invoice.class);
        verify(invoiceRepository).save(saved.capture());
        assertThat(saved.getValue().discount().orElseThrow().code()).isEqualTo("VERANO10");
    }

    @Test
    void reentregaDelMismoEventoNoConsumeNumeroNiGuardaNada() {
        when(processedEvents.alreadyProcessed(EVENT_ID)).thenReturn(true);

        Result result = useCase.execute(command(null));

        assertThat(result).isEqualTo(Result.DUPLICATE_EVENT);
        verifyNoInteractions(numberSequence);
        verify(invoiceRepository, never()).save(any());
        verify(processedEvents, never()).markProcessed(any());
    }

    @Test
    void pedidoYaFacturadoMarcaElEventoPeroNoDuplicaFactura() {
        when(processedEvents.alreadyProcessed(EVENT_ID)).thenReturn(false);
        when(invoiceRepository.existsByOrderId(ORDER_ID)).thenReturn(true);

        Result result = useCase.execute(command(null));

        assertThat(result).isEqualTo(Result.ALREADY_INVOICED);
        verifyNoInteractions(numberSequence);
        verify(invoiceRepository, never()).save(any());
        verify(processedEvents).markProcessed(EVENT_ID);
    }
}
