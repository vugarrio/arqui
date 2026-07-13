package com.arqui.billing.infrastructure.rest.mapper;

import com.arqui.billing.application.port.in.ListInvoicesUseCase.InvoicePage;
import com.arqui.billing.domain.model.Invoice;
import com.arqui.billing.infrastructure.rest.model.DiscountResponse;
import com.arqui.billing.infrastructure.rest.model.InvoiceLineResponse;
import com.arqui.billing.infrastructure.rest.model.InvoicePageResponse;
import com.arqui.billing.infrastructure.rest.model.InvoiceResponse;
import com.arqui.billing.infrastructure.rest.model.SellerResponse;
import com.arqui.billing.infrastructure.rest.model.TaxLineResponse;

import java.time.ZoneOffset;

/** Dominio → DTOs generados del contrato (los generados no se editan jamás). */
public final class InvoiceRestMapper {

    private InvoiceRestMapper() {
    }

    public static InvoiceResponse toResponse(Invoice invoice) {
        var response = new InvoiceResponse()
                .id(invoice.id().value())
                .number(invoice.number().formatted())
                .orderId(invoice.orderId())
                .issuedAt(invoice.issuedAt().atOffset(ZoneOffset.UTC))
                .paidAt(invoice.paidAt().atOffset(ZoneOffset.UTC))
                .currency(invoice.total().currency())
                .total(invoice.total().amount())
                .taxTotal(invoice.taxTotal().amount())
                .seller(new SellerResponse()
                        .legalName(invoice.seller().legalName())
                        .taxId(invoice.seller().taxId())
                        .address(invoice.seller().address()))
                .lines(invoice.lines().stream()
                        .map(line -> new InvoiceLineResponse()
                                .productId(line.productId())
                                .sku(line.sku())
                                .name(line.name())
                                .quantity(line.quantity())
                                .unitPrice(line.unitPrice().amount()))
                        .toList())
                .taxBreakdown(invoice.taxBreakdown().stream()
                        .map(tax -> new TaxLineResponse()
                                .ratePct(tax.ratePct())
                                .base(tax.base().amount())
                                .tax(tax.tax().amount()))
                        .toList());
        invoice.discount().ifPresent(discount -> response.discount(new DiscountResponse()
                .code(discount.code())
                .type(DiscountResponse.TypeEnum.valueOf(discount.type().name()))
                .value(discount.value())
                .amount(discount.amount().amount())));
        return response;
    }

    public static InvoicePageResponse toResponse(InvoicePage page) {
        return new InvoicePageResponse()
                .content(page.content().stream().map(InvoiceRestMapper::toResponse).toList())
                .page(page.page())
                .size(page.size())
                .totalElements(page.totalElements())
                .totalPages(page.totalPages());
    }
}
