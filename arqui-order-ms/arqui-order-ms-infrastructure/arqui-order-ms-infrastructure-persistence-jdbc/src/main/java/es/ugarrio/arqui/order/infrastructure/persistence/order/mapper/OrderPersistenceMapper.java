package es.ugarrio.arqui.order.infrastructure.persistence.order.mapper;

import es.ugarrio.arqui.order.domain.order.AppliedDiscount;
import es.ugarrio.arqui.order.domain.order.Order;
import es.ugarrio.arqui.order.domain.order.OrderLine;
import es.ugarrio.arqui.order.domain.order.OrderStatus;
import es.ugarrio.arqui.order.domain.order.ShippingAddress;
import es.ugarrio.arqui.order.domain.shared.Money;
import es.ugarrio.arqui.order.domain.shared.OrderId;
import es.ugarrio.arqui.order.domain.shared.ProductType;
import es.ugarrio.arqui.order.infrastructure.persistence.order.entity.OrderEntity;
import es.ugarrio.arqui.order.infrastructure.persistence.order.entity.OrderLineEntity;

import java.time.Instant;
import java.util.List;

/**
 * Mapper explícito entity ↔ domain del agregado Order. La reconstitución usa la factoría
 * {@link Order#reconstitute}: no re-valida transiciones ni recalcula totales de forma que
 * contradiga lo persistido. El estado sealed se serializa a token + timestamps y se
 * reconstruye con un switch exhaustivo — un estado nuevo rompe la compilación aquí.
 */
public final class OrderPersistenceMapper {

    private OrderPersistenceMapper() {
    }

    public static OrderEntity toEntity(Order order) {
        var status = order.status();
        var addr = order.shippingAddress();
        var lines = order.lines().stream().map(OrderPersistenceMapper::toEntity).toList();
        return new OrderEntity(
                order.id().value(),
                order.userId(),
                status.label(),
                order.total().amount(),
                order.total().currency(),
                order.taxTotal().amount(),
                order.discount() == null ? null : order.discount().code(),
                order.discount() == null ? null : order.discount().type(),
                order.discount() == null ? null : order.discount().value(),
                order.discount() == null ? null : order.discount().amount().amount(),
                order.idempotencyKey(),
                statusInstant(status, OrderStatus.PendingPayment.class),
                order.createdAt(),
                statusInstant(status, OrderStatus.Paid.class),
                statusInstant(status, OrderStatus.Shipped.class),
                statusInstant(status, OrderStatus.Delivered.class),
                statusInstant(status, OrderStatus.Expired.class),
                statusInstant(status, OrderStatus.PaymentFailed.class),
                statusInstant(status, OrderStatus.Cancelled.class),
                status instanceof OrderStatus.Cancelled c ? c.reason() : null,
                addr == null ? null : addr.recipient(),
                addr == null ? null : addr.street(),
                addr == null ? null : addr.line2(),
                addr == null ? null : addr.postalCode(),
                addr == null ? null : addr.city(),
                addr == null ? null : addr.province(),
                addr == null ? null : addr.countryCode(),
                addr == null ? null : addr.phone(),
                order.version(),
                lines);
    }

    public static Order toDomain(OrderEntity entity) {
        var status = toStatus(entity);
        var lines = entity.lines().stream().map(OrderPersistenceMapper::toDomain).toList();
        ShippingAddress address = entity.shipRecipient() == null ? null : new ShippingAddress(
                entity.shipRecipient(), entity.shipStreet(), entity.shipLine2(), entity.shipPostalCode(),
                entity.shipCity(), entity.shipProvince(), entity.shipCountry(), entity.shipPhone());
        var discount = entity.discountCode() == null ? null : new AppliedDiscount(
                entity.discountCode(), entity.discountType(), entity.discountValue(),
                Money.of(entity.discountAmount(), entity.currency()));
        return Order.reconstitute(
                OrderId.of(entity.id()),
                entity.userId(),
                lines,
                address,
                entity.idempotencyKey(),
                entity.createdAt(),
                discount,
                status,
                entity.version());
    }

    // ------------------------------------------------------------------ estado

    private static OrderStatus toStatus(OrderEntity e) {
        return switch (e.status()) {
            case "PENDING_PAYMENT" -> new OrderStatus.PendingPayment(e.expiresAt());
            case "PAID" -> new OrderStatus.Paid(e.paidAt());
            case "SHIPPED" -> new OrderStatus.Shipped(e.shippedAt());
            case "DELIVERED" -> new OrderStatus.Delivered(e.deliveredAt());
            case "EXPIRED" -> new OrderStatus.Expired(e.expiredAt());
            case "PAYMENT_FAILED" -> new OrderStatus.PaymentFailed(e.failedAt());
            case "CANCELLED" -> new OrderStatus.Cancelled(e.cancelledAt(), e.cancelledReason());
            default -> throw new IllegalStateException("Estado de pedido desconocido en BD: " + e.status());
        };
    }

    private static Instant statusInstant(OrderStatus status, Class<? extends OrderStatus> type) {
        return switch (status) {
            case OrderStatus.PendingPayment p -> type == OrderStatus.PendingPayment.class ? p.expiresAt() : null;
            case OrderStatus.Paid p -> type == OrderStatus.Paid.class ? p.paidAt() : null;
            case OrderStatus.Shipped s -> type == OrderStatus.Shipped.class ? s.shippedAt() : null;
            case OrderStatus.Delivered d -> type == OrderStatus.Delivered.class ? d.deliveredAt() : null;
            case OrderStatus.Expired ex -> type == OrderStatus.Expired.class ? ex.expiredAt() : null;
            case OrderStatus.PaymentFailed f -> type == OrderStatus.PaymentFailed.class ? f.failedAt() : null;
            case OrderStatus.Cancelled c -> type == OrderStatus.Cancelled.class ? c.cancelledAt() : null;
        };
    }

    // ------------------------------------------------------------------ líneas

    private static OrderLineEntity toEntity(OrderLine line) {
        return new OrderLineEntity(
                line.productId(),
                line.sku(),
                line.name(),
                line.type().name(),
                line.quantity(),
                line.unitPrice().amount(),
                line.unitPrice().currency(),
                line.taxRateId(),
                line.taxRatePct(),
                line.lineTotal().amount(),
                line.lineDiscount().amount(),
                line.digitalAssetRef());
    }

    private static OrderLine toDomain(OrderLineEntity e) {
        // line_discount_amount NULL = fila pre-cupones (sin backfill): descuento CERO
        var lineDiscount = e.lineDiscountAmount() == null
                ? Money.zero(e.unitPriceCurrency())
                : Money.of(e.lineDiscountAmount(), e.unitPriceCurrency());
        return new OrderLine(
                e.productId(),
                e.sku(),
                e.name(),
                ProductType.valueOf(e.productType()),
                e.quantity(),
                Money.of(e.unitPriceAmount(), e.unitPriceCurrency()),
                e.taxRateId(),
                e.taxRatePct(),
                e.digitalAssetRef(),
                lineDiscount);
    }
}
