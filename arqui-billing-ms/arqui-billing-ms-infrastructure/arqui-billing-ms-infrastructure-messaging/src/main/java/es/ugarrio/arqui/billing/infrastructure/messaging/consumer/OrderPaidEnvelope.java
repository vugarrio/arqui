package es.ugarrio.arqui.billing.infrastructure.messaging.consumer;

import es.ugarrio.arqui.billing.application.invoicing.command.IssueInvoiceCommand;
import es.ugarrio.arqui.billing.domain.model.DiscountSnapshot;
import es.ugarrio.arqui.billing.domain.model.InvoiceLine;
import es.ugarrio.arqui.billing.domain.model.Money;
import es.ugarrio.arqui.billing.domain.model.TaxLine;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Parser explícito del envelope versionado de arqui.order.events → IssueInvoiceCommand
 * (Jackson 3, tools.jackson). A mano y no por binding: el contrato es el Published
 * Language de order-ms (arqui-order-ms/contracts/order-paid.v1|v2.schema.json), no unos
 * records — patrón de notification-ms fase 3 (design.md D-3: calcar, no inventar).
 *
 * Consumer BILINGÜE: acepta v1 y v2 (= v1 + bloque OPCIONAL discount). En la práctica
 * siempre llega v2 (F4B-A2: arrancamos en latest, sin histórico), pero v1 es contrato
 * publicado y se soporta. La traducción construye VOs del dominio: sus compact
 * constructors validan la forma (payload inválido → excepción → DLQ).
 *
 * El topic también lleva OrderExpired: NO nos incumbe → Optional.empty() (ack sin
 * procesar — no se factura lo no cobrado). schemaVersion desconocida → excepción → DLQ.
 */
public final class OrderPaidEnvelope {

    private static final JsonMapper MAPPER = JsonMapper.builder().build();
    private static final Set<Integer> SUPPORTED_VERSIONS = Set.of(1, 2);

    private OrderPaidEnvelope() {
    }

    /** Evento que este consumidor no sabe procesar (versión desconocida): DLQ, no crash. */
    public static final class UnsupportedEventException extends RuntimeException {
        public UnsupportedEventException(String message) {
            super(message);
        }
    }

    /** empty() = evento de otro tipo (OrderExpired…): ignorar con ack. */
    public static Optional<IssueInvoiceCommand> parse(String rawMessage) {
        JsonNode root = MAPPER.readTree(rawMessage);
        String eventType = text(root, "eventType");
        if (!"OrderPaid".equals(eventType)) {
            return Optional.empty();
        }
        int schemaVersion = root.path("schemaVersion").asInt(-1);
        if (!SUPPORTED_VERSIONS.contains(schemaVersion)) {
            throw new UnsupportedEventException(
                    "schemaVersion no soportada para OrderPaid: " + schemaVersion);
        }

        UUID eventId = UUID.fromString(text(root, "eventId"));
        JsonNode payload = root.path("payload");

        List<InvoiceLine> lines = new ArrayList<>();
        for (JsonNode line : payload.path("lines")) {
            lines.add(new InvoiceLine(
                    UUID.fromString(text(line, "productId")),
                    text(line, "sku"),
                    text(line, "name"),
                    line.path("quantity").asInt(),
                    money(line.path("unitPrice"))));
            // type/digitalAssetRef del evento NO se copian: irrelevantes para la factura (design.md §3)
        }

        List<TaxLine> taxBreakdown = new ArrayList<>();
        for (JsonNode tax : payload.path("taxBreakdown")) {
            taxBreakdown.add(new TaxLine(
                    tax.path("ratePct").decimalValue(),
                    money(tax.path("base")),
                    money(tax.path("tax"))));
        }

        // Bloque opcional de v2; ausente en v1 y en pedidos sin cupón → null.
        DiscountSnapshot discount = null;
        if (payload.hasNonNull("discount")) {
            JsonNode discountNode = payload.get("discount");
            discount = new DiscountSnapshot(
                    text(discountNode, "code"),
                    DiscountSnapshot.Type.valueOf(text(discountNode, "type")),
                    discountNode.path("value").decimalValue(),
                    money(discountNode.path("amount")));
        }

        return Optional.of(new IssueInvoiceCommand(
                eventId,
                UUID.fromString(text(payload, "orderId")),
                UUID.fromString(text(payload, "userId")),
                Instant.parse(text(payload, "paidAt")),
                money(payload.path("total")),
                money(payload.path("taxTotal")),
                taxBreakdown,
                discount,
                lines));
    }

    private static Money money(JsonNode node) {
        return Money.of(scaled(node.path("amount").decimalValue()), text(node, "currency"));
    }

    /** Los importes JSON pueden venir sin decimales (121 en vez de 121.00): normaliza a 2. */
    private static BigDecimal scaled(BigDecimal amount) {
        return amount.scale() < 2 ? amount.setScale(2) : amount;
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node.path(field);
        if (value.isMissingNode() || value.isNull()) {
            throw new IllegalArgumentException("Campo obligatorio ausente en el evento: " + field);
        }
        return value.asString();
    }
}
