package es.ugarrio.arqui.billing.bootstrap.rest;

import es.ugarrio.arqui.billing.application.port.in.GetInvoiceUseCase;
import es.ugarrio.arqui.billing.application.port.in.ListInvoicesUseCase;
import es.ugarrio.arqui.billing.application.port.in.RenderInvoicePdfUseCase;
import es.ugarrio.arqui.billing.bootstrap.config.SecurityConfig;
import es.ugarrio.arqui.billing.domain.exception.InvoiceNotFoundException;
import es.ugarrio.arqui.billing.domain.model.Invoice;
import es.ugarrio.arqui.billing.domain.model.InvoiceId;
import es.ugarrio.arqui.billing.domain.model.InvoiceLine;
import es.ugarrio.arqui.billing.domain.model.InvoiceNumber;
import es.ugarrio.arqui.billing.domain.model.Money;
import es.ugarrio.arqui.billing.domain.model.SellerSnapshot;
import es.ugarrio.arqui.billing.infrastructure.rest.controller.InvoiceController;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Slice de la superficie de seguridad (design.md §6 y §10.6): 401 sin token, 200 del
 * dueño, 404 de factura ajena/inexistente (misma respuesta: no se filtra existencia),
 * 403 del listado sin rol y descarga de PDF con Content-Disposition.
 */
@WebMvcTest(controllers = InvoiceController.class)
@Import({SecurityConfig.class, es.ugarrio.arqui.platform.security.ArquiSecurityAutoConfiguration.class})
class InvoiceControllerSecurityTest {

    private static final UUID OWNER = UUID.randomUUID();

    @Autowired
    MockMvc mockMvc;

    @MockitoBean
    JwtDecoder jwtDecoder; // el resource server exige un decoder; aquí se autentica con jwt() post-processor

    @MockitoBean
    GetInvoiceUseCase getInvoiceUseCase;
    @MockitoBean
    ListInvoicesUseCase listInvoicesUseCase;
    @MockitoBean
    RenderInvoicePdfUseCase renderInvoicePdfUseCase;

    private static Invoice invoice() {
        var eur = Money.of(new BigDecimal("121.00"), "EUR");
        return Invoice.reconstitute(
                InvoiceId.generate(), new InvoiceNumber("F2026", 1), UUID.randomUUID(), OWNER,
                Instant.parse("2026-07-12T10:15:35Z"), Instant.parse("2026-07-12T10:15:30Z"),
                eur, Money.of(new BigDecimal("21.00"), "EUR"),
                List.of(new InvoiceLine(UUID.randomUUID(), "SKU-1", "Producto", 1,
                        Money.of(new BigDecimal("100.00"), "EUR"))),
                List.of(), null,
                new SellerSnapshot("Arqui Tienda Demo S.L.", "B00000000", "Calle Falsa 123"));
    }

    @Test
    void sinTokenTodaLaApiDevuelve401() throws Exception {
        mockMvc.perform(get("/api/invoices/by-order/{orderId}", UUID.randomUUID()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
        mockMvc.perform(get("/api/invoices"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void elDuenoConsultaSuFacturaPorPedido() throws Exception {
        var invoice = invoice();
        when(getInvoiceUseCase.byOrderId(eq(invoice.orderId()), any())).thenReturn(invoice);

        mockMvc.perform(get("/api/invoices/by-order/{orderId}", invoice.orderId())
                        .with(jwt().jwt(jwt -> jwt.subject(OWNER.toString()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.number").value("F2026-000001"))
                .andExpect(jsonPath("$.total").value(121.00))
                .andExpect(jsonPath("$.seller.taxId").value("B00000000"));
    }

    @Test
    void facturaAjenaOInexistenteRespondeElMismo404() throws Exception {
        when(getInvoiceUseCase.byOrderId(any(), any()))
                .thenThrow(new InvoiceNotFoundException("pedido ajeno o inexistente"));

        mockMvc.perform(get("/api/invoices/by-order/{orderId}", UUID.randomUUID())
                        .with(jwt().jwt(jwt -> jwt.subject(UUID.randomUUID().toString()))))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("INVOICE_NOT_FOUND"));
    }

    @Test
    void elListadoSinRolAdminDevuelve403() throws Exception {
        mockMvc.perform(get("/api/invoices")
                        .with(jwt().jwt(jwt -> jwt.subject(OWNER.toString()))
                                .authorities(new SimpleGrantedAuthority("ROLE_USER"))))
                .andExpect(status().isForbidden());
    }

    @Test
    void elGestorListaFacturas() throws Exception {
        when(listInvoicesUseCase.list(anyInt(), anyInt()))
                .thenReturn(new ListInvoicesUseCase.InvoicePage(List.of(invoice()), 0, 20, 1, 1));

        mockMvc.perform(get("/api/invoices")
                        .with(jwt().jwt(jwt -> jwt.subject(UUID.randomUUID().toString()))
                                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].number").value("F2026-000001"));
    }

    @Test
    void laDescargaDePdfLlevaContentDisposition() throws Exception {
        when(renderInvoicePdfUseCase.render(any(), any()))
                .thenReturn(new RenderInvoicePdfUseCase.PdfDocument("F2026-000001.pdf", "%PDF-".getBytes()));

        mockMvc.perform(get("/api/invoices/{invoiceId}/pdf", UUID.randomUUID())
                        .with(jwt().jwt(jwt -> jwt.subject(OWNER.toString()))))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_PDF))
                .andExpect(header().string("Content-Disposition",
                        "attachment; filename=\"F2026-000001.pdf\""));
    }
}
