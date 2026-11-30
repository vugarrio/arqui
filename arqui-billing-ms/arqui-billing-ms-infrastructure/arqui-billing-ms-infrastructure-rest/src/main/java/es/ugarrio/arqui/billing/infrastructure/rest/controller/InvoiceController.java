package es.ugarrio.arqui.billing.infrastructure.rest.controller;

import es.ugarrio.arqui.billing.application.port.in.GetInvoiceUseCase;
import es.ugarrio.arqui.billing.application.port.in.ListInvoicesUseCase;
import es.ugarrio.arqui.billing.application.port.in.RenderInvoicePdfUseCase;
import es.ugarrio.arqui.billing.application.port.in.Requester;
import es.ugarrio.arqui.billing.domain.model.InvoiceId;
import es.ugarrio.arqui.billing.infrastructure.rest.api.InvoicesApi;
import es.ugarrio.arqui.billing.infrastructure.rest.mapper.InvoiceRestMapper;
import es.ugarrio.arqui.billing.infrastructure.rest.model.InvoicePageResponse;
import es.ugarrio.arqui.billing.infrastructure.rest.model.InvoiceResponse;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * Implementa las interfaces generadas del contrato (API-first: lo generado no se edita).
 * Autorización (design.md §6): el JWT ya lo validó la SecurityFilterChain; aquí se
 * construye el Requester (sub + ROLE_ADMIN) y las queries deciden la visibilidad —
 * dueño ajeno responde 404 vía InvoiceNotFoundException (no se filtra existencia).
 * El 403 del listado sin rol lo corta la chain (SecurityConfig), no @PreAuthorize:
 * method security proxificaría el controller y perdería los mappings del interface.
 */
@RestController
public class InvoiceController implements InvoicesApi {

    /** sub que no es UUID (p. ej. cuenta de servicio): nunca es dueño de una factura. */
    private static final UUID NO_OWNER = new UUID(0, 0);

    private final GetInvoiceUseCase getInvoice;
    private final ListInvoicesUseCase listInvoices;
    private final RenderInvoicePdfUseCase renderInvoicePdf;

    public InvoiceController(GetInvoiceUseCase getInvoice,
                             ListInvoicesUseCase listInvoices,
                             RenderInvoicePdfUseCase renderInvoicePdf) {
        this.getInvoice = getInvoice;
        this.listInvoices = listInvoices;
        this.renderInvoicePdf = renderInvoicePdf;
    }

    @Override
    public ResponseEntity<InvoiceResponse> getInvoiceByOrder(UUID orderId) {
        return ResponseEntity.ok(InvoiceRestMapper.toResponse(
                getInvoice.byOrderId(orderId, requester())));
    }

    @Override
    public ResponseEntity<InvoiceResponse> getInvoice(UUID invoiceId) {
        return ResponseEntity.ok(InvoiceRestMapper.toResponse(
                getInvoice.byId(InvoiceId.of(invoiceId), requester())));
    }

    @Override
    public ResponseEntity<Resource> downloadInvoicePdf(UUID invoiceId) {
        var pdf = renderInvoicePdf.render(InvoiceId.of(invoiceId), requester());
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + pdf.filename() + "\"")
                .contentType(MediaType.APPLICATION_PDF)
                .body(new ByteArrayResource(pdf.content()));
    }

    @Override
    public ResponseEntity<InvoicePageResponse> listInvoices(Integer page, Integer size) {
        return ResponseEntity.ok(InvoiceRestMapper.toResponse(listInvoices.list(page, size)));
    }

    private static Requester requester() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        boolean manager = authentication.getAuthorities().stream()
                .anyMatch(authority -> "ROLE_ADMIN".equals(authority.getAuthority()));
        return new Requester(parseSub(authentication.getName()), manager);
    }

    private static UUID parseSub(String sub) {
        try {
            return UUID.fromString(sub);
        } catch (IllegalArgumentException notAUuid) {
            return NO_OWNER;
        }
    }
}
