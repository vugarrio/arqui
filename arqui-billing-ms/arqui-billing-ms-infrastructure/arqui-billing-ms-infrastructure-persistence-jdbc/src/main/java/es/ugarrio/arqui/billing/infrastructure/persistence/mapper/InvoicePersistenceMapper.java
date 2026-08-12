package es.ugarrio.arqui.billing.infrastructure.persistence.mapper;

import es.ugarrio.arqui.billing.domain.model.DiscountSnapshot;
import es.ugarrio.arqui.billing.domain.model.Invoice;
import es.ugarrio.arqui.billing.domain.model.InvoiceId;
import es.ugarrio.arqui.billing.domain.model.InvoiceLine;
import es.ugarrio.arqui.billing.domain.model.InvoiceNumber;
import es.ugarrio.arqui.billing.domain.model.Money;
import es.ugarrio.arqui.billing.domain.model.SellerSnapshot;
import es.ugarrio.arqui.billing.domain.model.TaxLine;
import es.ugarrio.arqui.billing.infrastructure.persistence.entity.InvoiceEntity;
import es.ugarrio.arqui.billing.infrastructure.persistence.entity.InvoiceLineEntity;
import es.ugarrio.arqui.billing.infrastructure.persistence.entity.InvoiceTaxLineEntity;

import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Traducción dominio ↔ entidad. Sin estado y sin framework: métodos estáticos.
 * La moneda se aplana a la cabecera al escribir (única por factura) y se re-expande
 * a cada Money al leer. El desglose de IVA se reordena por tipo al leer (viene de un
 * Set: el orden de inserción no se conserva).
 */
public final class InvoicePersistenceMapper {

    private InvoicePersistenceMapper() {
    }

    public static InvoiceEntity toEntity(Invoice invoice) {
        var discount = invoice.discount().orElse(null);
        return new InvoiceEntity(
                invoice.id().value(),
                invoice.number().series(),
                invoice.number().number(),
                invoice.orderId(),
                invoice.userId(),
                invoice.issuedAt(),
                invoice.paidAt(),
                invoice.total().currency(),
                invoice.total().amount(),
                invoice.taxTotal().amount(),
                discount != null ? discount.code() : null,
                discount != null ? discount.type().name() : null,
                discount != null ? discount.value() : null,
                discount != null ? discount.amount().amount() : null,
                invoice.seller().legalName(),
                invoice.seller().taxId(),
                invoice.seller().address(),
                invoice.lines().stream()
                        .map(line -> new InvoiceLineEntity(line.productId(), line.sku(), line.name(),
                                line.quantity(), line.unitPrice().amount()))
                        .toList(),
                invoice.taxBreakdown().stream()
                        .map(tax -> new InvoiceTaxLineEntity(tax.ratePct(), tax.base().amount(), tax.tax().amount()))
                        .collect(Collectors.toSet()));
    }

    public static Invoice toDomain(InvoiceEntity entity) {
        String currency = entity.currency();

        List<InvoiceLine> lines = entity.lines().stream()
                .map(line -> new InvoiceLine(line.productId(), line.sku(), line.name(),
                        line.quantity(), Money.of(line.unitPrice(), currency)))
                .toList();

        List<TaxLine> taxBreakdown = entity.taxLines().stream()
                .map(tax -> new TaxLine(tax.ratePct(), Money.of(tax.base(), currency), Money.of(tax.tax(), currency)))
                .sorted(Comparator.comparing(TaxLine::ratePct))
                .toList();

        DiscountSnapshot discount = entity.discountCode() == null ? null
                : new DiscountSnapshot(entity.discountCode(),
                        DiscountSnapshot.Type.valueOf(entity.discountType()),
                        entity.discountValue(),
                        Money.of(entity.discountAmount(), currency));

        return Invoice.reconstitute(
                InvoiceId.of(entity.id()),
                new InvoiceNumber(entity.series(), entity.number()),
                entity.orderId(),
                entity.userId(),
                entity.issuedAt(),
                entity.paidAt(),
                Money.of(entity.total(), currency),
                Money.of(entity.taxTotal(), currency),
                lines,
                taxBreakdown,
                discount,
                new SellerSnapshot(entity.sellerLegalName(), entity.sellerTaxId(), entity.sellerAddress()));
    }
}
