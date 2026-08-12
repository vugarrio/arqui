package es.ugarrio.arqui.order.infrastructure.rest.mapper;

import es.ugarrio.arqui.order.application.cart.result.CartView;
import es.ugarrio.arqui.order.domain.order.Order;
import es.ugarrio.arqui.order.domain.order.OrderLine;
import es.ugarrio.arqui.order.domain.order.OrderStatus;
import es.ugarrio.arqui.order.domain.order.ShippingAddress;
import es.ugarrio.arqui.order.domain.order.TaxBreakdown;
import es.ugarrio.arqui.order.infrastructure.rest.model.CartCoupon;
import es.ugarrio.arqui.order.infrastructure.rest.model.CartLine;
import es.ugarrio.arqui.order.infrastructure.rest.model.CartResponse;
import es.ugarrio.arqui.order.infrastructure.rest.model.Money;
import es.ugarrio.arqui.order.infrastructure.rest.model.OrderDiscount;
import es.ugarrio.arqui.order.infrastructure.rest.model.OrderResponse;
import es.ugarrio.arqui.order.infrastructure.rest.model.OrderSummary;
import es.ugarrio.arqui.order.infrastructure.rest.model.ProductType;
import es.ugarrio.arqui.order.infrastructure.rest.model.TaxBreakdownLine;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

/**
 * Mapper explícito domain → DTO generado (a mano, sin MapStruct). Lo generado no se edita;
 * este mapper es el único punto que conoce la forma HTTP. Money del contrato usa Double: la
 * conversión desde BigDecimal se hace aquí y solo aquí.
 */
public final class OrderRestMapper {

    private OrderRestMapper() {
    }

    // ------------------------------------------------------------------ pedido

    public static OrderResponse toOrderResponse(Order order, int attemptsUsed, int attemptsMax) {
        var response = new OrderResponse();
        response.setId(order.id().value());
        response.setUserId(order.userId());
        response.setStatus(toStatus(order.status()));
        response.setCreatedAt(toOffset(order.createdAt()));
        response.setExpiresAt(order.expiresAt() == null ? null : toOffset(order.expiresAt()));
        response.setTotal(money(order.total().amount(), order.total().currency()));
        response.setTaxTotal(money(order.taxTotal().amount(), order.taxTotal().currency()));
        response.setTaxBreakdown(taxBreakdown(order.taxBreakdown()));
        response.setLines(order.lines().stream().map(OrderRestMapper::orderLine).toList());
        response.setShippingAddress(shippingAddress(order.shippingAddress()));
        response.setFullyDigital(order.isFullyDigital());
        response.setPaymentAttemptsUsed(attemptsUsed);
        response.setPaymentAttemptsMax(attemptsMax);
        if (order.discount() != null) {
            // Solo con cupón (I-23): sin él, total ya es el bruto y no viaja nada extra.
            response.setGrossTotal(money(order.grossTotal().amount(), order.grossTotal().currency()));
            var discount = new OrderDiscount();
            discount.setCode(order.discount().code());
            discount.setType(OrderDiscount.TypeEnum.fromValue(order.discount().type()));
            discount.setValue(order.discount().value().doubleValue());
            discount.setAmount(money(order.discount().amount().amount(),
                    order.discount().amount().currency()));
            response.setDiscount(discount);
        }
        return response;
    }

    public static OrderSummary toOrderSummary(Order order) {
        var summary = new OrderSummary();
        summary.setId(order.id().value());
        summary.setUserId(order.userId());
        summary.setStatus(toStatus(order.status()));
        summary.setCreatedAt(toOffset(order.createdAt()));
        summary.setTotal(money(order.total().amount(), order.total().currency()));
        summary.setItemCount(order.lines().stream().mapToInt(OrderLine::quantity).sum());
        return summary;
    }

    // ------------------------------------------------------------------ carrito

    public static CartResponse toCartResponse(CartView view) {
        var response = new CartResponse();
        response.setCartId(view.cartId());
        response.setTotal(money(view.total().amount(), view.total().currency()));
        response.setLines(view.lines().stream().map(OrderRestMapper::cartLine).toList());
        response.setCoupon(cartCoupon(view.coupon()));
        return response;
    }

    private static CartCoupon cartCoupon(CartView.Coupon coupon) {
        if (coupon == null) {
            return null;
        }
        var dto = new CartCoupon();
        dto.setCode(coupon.code());
        dto.setStatus(coupon.applicable() ? CartCoupon.StatusEnum.APPLICABLE
                : CartCoupon.StatusEnum.NOT_APPLICABLE);
        dto.setReason(coupon.reasonCode() == null ? null
                : CartCoupon.ReasonEnum.fromValue(coupon.reasonCode()));
        dto.setMinimumRequired(coupon.minimumRequired() == null ? null
                : money(coupon.minimumRequired().amount(), coupon.minimumRequired().currency()));
        dto.setDiscountAmount(coupon.discountAmount() == null ? null
                : money(coupon.discountAmount().amount(), coupon.discountAmount().currency()));
        dto.setTotalAfterDiscount(coupon.totalAfterDiscount() == null ? null
                : money(coupon.totalAfterDiscount().amount(), coupon.totalAfterDiscount().currency()));
        return dto;
    }

    // ------------------------------------------------------------------ privados

    private static CartLine cartLine(CartView.Line line) {
        var dto = new CartLine();
        dto.setProductId(line.productId());
        dto.setSku(line.sku());
        dto.setName(line.name());
        dto.setQuantity(line.quantity());
        dto.setUnitPrice(line.unitPrice() == null ? null
                : money(line.unitPrice().amount(), line.unitPrice().currency()));
        dto.setLineTotal(line.lineTotal() == null ? null
                : money(line.lineTotal().amount(), line.lineTotal().currency()));
        dto.setMainImageUrl(line.mainImageUrl());
        dto.setPurchasable(line.purchasable());
        return dto;
    }

    private static es.ugarrio.arqui.order.infrastructure.rest.model.OrderLine orderLine(OrderLine line) {
        var dto = new es.ugarrio.arqui.order.infrastructure.rest.model.OrderLine();
        dto.setProductId(line.productId());
        dto.setSku(line.sku());
        dto.setName(line.name());
        dto.setType(ProductType.valueOf(line.type().name()));
        dto.setQuantity(line.quantity());
        dto.setUnitPrice(money(line.unitPrice().amount(), line.unitPrice().currency()));
        dto.setLineTotal(money(line.lineTotal().amount(), line.lineTotal().currency()));
        dto.setTaxRatePct(line.taxRatePct().doubleValue());
        dto.setDigitalAssetRef(line.digitalAssetRef());
        return dto;
    }

    private static List<TaxBreakdownLine> taxBreakdown(TaxBreakdown breakdown) {
        return breakdown.lines().stream().map(line -> {
            var dto = new TaxBreakdownLine();
            dto.setRatePct(line.ratePct().doubleValue());
            dto.setBase(money(line.base().amount(), line.base().currency()));
            dto.setTax(money(line.tax().amount(), line.tax().currency()));
            return dto;
        }).toList();
    }

    private static es.ugarrio.arqui.order.infrastructure.rest.model.ShippingAddress shippingAddress(
            ShippingAddress address) {
        if (address == null) {
            return null;
        }
        var dto = new es.ugarrio.arqui.order.infrastructure.rest.model.ShippingAddress();
        dto.setRecipient(address.recipient());
        dto.setStreet(address.street());
        dto.setLine2(address.line2());
        dto.setPostalCode(address.postalCode());
        dto.setCity(address.city());
        dto.setProvince(address.province());
        dto.setCountryCode(address.countryCode());
        dto.setPhone(address.phone());
        return dto;
    }

    private static Money money(BigDecimal amount, String currency) {
        var dto = new Money();
        dto.setAmount(amount.doubleValue());
        dto.setCurrency(currency);
        return dto;
    }

    private static es.ugarrio.arqui.order.infrastructure.rest.model.OrderStatus toStatus(OrderStatus status) {
        return es.ugarrio.arqui.order.infrastructure.rest.model.OrderStatus.fromValue(status.label());
    }

    private static OffsetDateTime toOffset(java.time.Instant instant) {
        return instant.atOffset(ZoneOffset.UTC);
    }
}
