package es.ugarrio.arqui.order.infrastructure.messaging.outbox;

import es.ugarrio.arqui.order.domain.order.TaxBreakdown;
import es.ugarrio.arqui.order.domain.order.event.OrderDelivered;
import es.ugarrio.arqui.order.domain.order.event.OrderEvent;
import es.ugarrio.arqui.order.domain.order.event.OrderExpired;
import es.ugarrio.arqui.order.domain.order.event.OrderPaid;
import es.ugarrio.arqui.order.domain.order.event.OrderShipped;
import es.ugarrio.arqui.order.domain.shared.Money;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

import java.time.Instant;
import java.util.UUID;

/**
 * Serialización explícita evento de dominio → JSON (Jackson 3, tools.jackson). A mano, no
 * por reflexión: el JSON es el Published Language del contexto Pedidos y su forma es
 * contrato (contracts/order-*.v1.schema.json), no un accidente de los nombres de los records.
 *
 * Decisión 7 del diseño: OrderPaid lleva userId, NUNCA email (sin PII en el bus).
 * El envelope técnico lo añade {@link #envelope} al publicar.
 */
public final class OrderEventJsonMapper {

    private static final JsonMapper MAPPER = JsonMapper.builder().build();

    /** Fila lista para la outbox: tipo, versión de esquema y payload de negocio. */
    public record MappedEvent(String eventType, int schemaVersion, String payloadJson) {
    }

    private OrderEventJsonMapper() {
    }

    /**
     * Switch exhaustivo (sealed): un evento nuevo sin mapeo rompe la compilación.
     * OrderPaid publica SIEMPRE schemaVersion 2 desde fase 4 (D-F4-1): con o sin cupón —
     * un pedido sin cupón es un v2 sin bloque discount. v1 es historia publicada.
     */
    public static MappedEvent map(OrderEvent event) {
        return switch (event) {
            case OrderPaid e -> new MappedEvent("OrderPaid", 2, orderPaidPayload(e));
            case OrderExpired e -> new MappedEvent("OrderExpired", 1, orderExpiredPayload(e));
            case OrderShipped e -> new MappedEvent("OrderShipped", 1, orderShippedPayload(e));
            case OrderDelivered e -> new MappedEvent("OrderDelivered", 1, orderDeliveredPayload(e));
        };
    }

    /** Envelope versionado del mensaje publicado en arqui.order.events (diseño §4.4). */
    public static String envelope(UUID eventId, String eventType, int schemaVersion,
                                  Instant occurredOn, UUID aggregateId, String payloadJson) {
        ObjectNode envelope = MAPPER.createObjectNode();
        envelope.put("eventId", eventId.toString());
        envelope.put("eventType", eventType);
        envelope.put("schemaVersion", schemaVersion);
        envelope.put("occurredOn", occurredOn.toString());
        envelope.put("aggregateId", aggregateId.toString());
        envelope.set("payload", MAPPER.readTree(payloadJson));
        return MAPPER.writeValueAsString(envelope);
    }

    // ------------------------------------------------------------------ payloads

    private static String orderPaidPayload(OrderPaid e) {
        ObjectNode node = MAPPER.createObjectNode();
        node.put("orderId", e.orderId().value().toString());
        node.put("userId", e.userId().toString());
        node.put("paidAt", e.paidAt().toString());
        node.set("total", money(e.total()));
        node.set("taxTotal", money(e.taxTotal()));
        node.set("taxBreakdown", taxBreakdown(e.taxBreakdown()));
        if (e.discount() != null) {
            // Bloque opcional v2 (D-F4-1): solo aparece si el pedido llevó cupón (I-23).
            ObjectNode discount = node.putObject("discount");
            discount.put("code", e.discount().code());
            discount.put("type", e.discount().type());
            discount.put("value", e.discount().value());
            discount.set("amount", money(e.discount().amount()));
        }
        ArrayNode lines = node.putArray("lines");
        for (OrderPaid.Line line : e.lines()) {
            ObjectNode l = lines.addObject();
            l.put("productId", line.productId().toString());
            l.put("sku", line.sku());
            l.put("name", line.name());
            l.put("type", line.type().name());
            l.put("quantity", line.quantity());
            l.set("unitPrice", money(line.unitPrice()));
            l.put("digitalAssetRef", line.digitalAssetRef());
        }
        return MAPPER.writeValueAsString(node);
    }

    private static String orderExpiredPayload(OrderExpired e) {
        ObjectNode node = MAPPER.createObjectNode();
        node.put("orderId", e.orderId().value().toString());
        node.put("userId", e.userId().toString());
        node.put("expiredAt", e.expiredAt().toString());
        node.set("total", money(e.total()));
        ArrayNode lines = node.putArray("lines");
        for (OrderExpired.Line line : e.lines()) {
            ObjectNode l = lines.addObject();
            l.put("productId", line.productId().toString());
            l.put("sku", line.sku());
            l.put("name", line.name());
            l.put("quantity", line.quantity());
        }
        return MAPPER.writeValueAsString(node);
    }

    private static String orderShippedPayload(OrderShipped e) {
        ObjectNode node = MAPPER.createObjectNode();
        node.put("orderId", e.orderId().value().toString());
        node.put("userId", e.userId().toString());
        node.put("shippedAt", e.shippedAt().toString());
        return MAPPER.writeValueAsString(node);
    }

    private static String orderDeliveredPayload(OrderDelivered e) {
        ObjectNode node = MAPPER.createObjectNode();
        node.put("orderId", e.orderId().value().toString());
        node.put("userId", e.userId().toString());
        node.put("deliveredAt", e.deliveredAt().toString());
        return MAPPER.writeValueAsString(node);
    }

    private static ArrayNode taxBreakdown(TaxBreakdown breakdown) {
        ArrayNode array = MAPPER.createArrayNode();
        for (TaxBreakdown.TaxLine line : breakdown.lines()) {
            ObjectNode node = array.addObject();
            node.put("ratePct", line.ratePct());
            node.set("base", money(line.base()));
            node.set("tax", money(line.tax()));
        }
        return array;
    }

    private static ObjectNode money(Money money) {
        ObjectNode node = MAPPER.createObjectNode();
        node.put("amount", money.amount());
        node.put("currency", money.currency());
        return node;
    }
}
