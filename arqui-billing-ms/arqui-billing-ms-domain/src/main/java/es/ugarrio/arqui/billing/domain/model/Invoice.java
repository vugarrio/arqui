package es.ugarrio.arqui.billing.domain.model;

import es.ugarrio.arqui.billing.domain.exception.InvalidInvoiceDataException;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Root del agregado: el documento fiscal inmutable que acredita una venta ya cobrada.
 * Nace COMPLETO con {@link #issue} y jamás muta (I-3): cero métodos de mutación por
 * construcción — toda corrección futura sería un documento nuevo (rectificativa, fuera de v1).
 *
 * Clase y no record por coherencia de reconstitución con los demás roots del monorepo
 * (design.md D-1). Sin pullDomainEvents(): billing no publica eventos (analysis §5).
 *
 * issue() valida coherencia mínima (líneas no vacías, total positivo, moneda única) pero
 * NO recalcula ni verifica la aritmética del evento (I-4: los importes son copia literal;
 * la fuente de verdad del cálculo es order-ms).
 */
public final class Invoice {

    private final InvoiceId id;
    private final InvoiceNumber number;
    private final UUID orderId;
    private final UUID userId;
    private final Instant issuedAt;
    private final Instant paidAt;
    private final Money total;
    private final Money taxTotal;
    private final List<InvoiceLine> lines;
    private final List<TaxLine> taxBreakdown;
    private final DiscountSnapshot discount;   // null = pedido sin cupón (o evento v1)
    private final SellerSnapshot seller;

    private Invoice(InvoiceId id, InvoiceNumber number, UUID orderId, UUID userId,
                    Instant issuedAt, Instant paidAt, Money total, Money taxTotal,
                    List<InvoiceLine> lines, List<TaxLine> taxBreakdown,
                    DiscountSnapshot discount, SellerSnapshot seller) {
        this.id = Objects.requireNonNull(id, "id");
        this.number = Objects.requireNonNull(number, "number");
        this.orderId = Objects.requireNonNull(orderId, "orderId");
        this.userId = Objects.requireNonNull(userId, "userId");
        this.issuedAt = Objects.requireNonNull(issuedAt, "issuedAt");
        this.paidAt = Objects.requireNonNull(paidAt, "paidAt");
        this.total = Objects.requireNonNull(total, "total");
        this.taxTotal = Objects.requireNonNull(taxTotal, "taxTotal");
        this.lines = List.copyOf(Objects.requireNonNull(lines, "lines"));
        this.taxBreakdown = List.copyOf(Objects.requireNonNull(taxBreakdown, "taxBreakdown"));
        this.discount = discount;
        this.seller = Objects.requireNonNull(seller, "seller");
    }

    /** Emisión: única vía de creación de negocio. Valida coherencia mínima (no aritmética, I-4). */
    public static Invoice issue(InvoiceId id, InvoiceNumber number, UUID orderId, UUID userId,
                                Instant issuedAt, Instant paidAt, Money total, Money taxTotal,
                                List<InvoiceLine> lines, List<TaxLine> taxBreakdown,
                                DiscountSnapshot discount, SellerSnapshot seller) {
        if (lines == null || lines.isEmpty()) {
            throw new InvalidInvoiceDataException("La factura requiere al menos una línea");
        }
        if (total == null || !total.isPositive()) {
            throw new InvalidInvoiceDataException("El total de la factura debe ser positivo");
        }
        requireSingleCurrency(total, taxTotal, lines, taxBreakdown, discount);
        return new Invoice(id, number, orderId, userId, issuedAt, paidAt,
                total, taxTotal, lines, taxBreakdown, discount, seller);
    }

    /** Rehidratación desde persistencia: lo guardado ya pasó por issue() en su día. */
    public static Invoice reconstitute(InvoiceId id, InvoiceNumber number, UUID orderId, UUID userId,
                                       Instant issuedAt, Instant paidAt, Money total, Money taxTotal,
                                       List<InvoiceLine> lines, List<TaxLine> taxBreakdown,
                                       DiscountSnapshot discount, SellerSnapshot seller) {
        return new Invoice(id, number, orderId, userId, issuedAt, paidAt,
                total, taxTotal, lines, taxBreakdown, discount, seller);
    }

    /** Moneda única en TODOS los Money de la factura: total, IVA, líneas, desglose y descuento. */
    private static void requireSingleCurrency(Money total, Money taxTotal,
                                              List<InvoiceLine> lines, List<TaxLine> taxBreakdown,
                                              DiscountSnapshot discount) {
        String currency = total.currency();
        if (taxTotal != null && !currency.equals(taxTotal.currency())) {
            throw new InvalidInvoiceDataException("Moneda mixta en la factura: total en " + currency
                    + ", taxTotal en " + taxTotal.currency());
        }
        for (InvoiceLine line : lines) {
            if (!currency.equals(line.unitPrice().currency())) {
                throw new InvalidInvoiceDataException("Moneda mixta en la factura: línea '" + line.sku()
                        + "' en " + line.unitPrice().currency() + ", total en " + currency);
            }
        }
        for (TaxLine taxLine : taxBreakdown) {
            if (!currency.equals(taxLine.base().currency()) || !currency.equals(taxLine.tax().currency())) {
                throw new InvalidInvoiceDataException("Moneda mixta en el desglose de IVA (tipo "
                        + taxLine.ratePct() + "%)");
            }
        }
        if (discount != null && !currency.equals(discount.amount().currency())) {
            throw new InvalidInvoiceDataException("Moneda mixta en el descuento: "
                    + discount.amount().currency() + ", total en " + currency);
        }
    }

    public InvoiceId id() {
        return id;
    }

    public InvoiceNumber number() {
        return number;
    }

    public UUID orderId() {
        return orderId;
    }

    public UUID userId() {
        return userId;
    }

    public Instant issuedAt() {
        return issuedAt;
    }

    public Instant paidAt() {
        return paidAt;
    }

    public Money total() {
        return total;
    }

    public Money taxTotal() {
        return taxTotal;
    }

    public List<InvoiceLine> lines() {
        return lines;
    }

    public List<TaxLine> taxBreakdown() {
        return taxBreakdown;
    }

    public Optional<DiscountSnapshot> discount() {
        return Optional.ofNullable(discount);
    }

    public SellerSnapshot seller() {
        return seller;
    }
}
