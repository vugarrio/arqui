package es.ugarrio.arqui.notification.messaging.consumer;

import es.ugarrio.arqui.notification.usecase.ProcessOrderPaidCommand;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Parser explicito del envelope versionado de arqui.order.events → ProcessOrderPaidCommand
 * (Jackson 3, tools.jackson). A mano y no por binding: el contrato es el Published Language
 * de order-ms (arqui-order-ms/contracts/order-paid.v1|v2.schema.json), no unos records.
 *
 * Consumer BILINGUE (fase 4, D-F4-1): acepta v1 (historico, el topic arranca en earliest)
 * y v2 (= v1 + bloque OPCIONAL discount, que aqui se traduce a command.discount para que
 * el email explique el total). total y taxBreakdown de v2 ya llegan netos: nada que calcular.
 *
 * El topic tambien lleva OrderExpired: NO nos incumbe → Optional.empty() (se ackea sin
 * procesar, sin DLQ — no es un error). schemaVersion desconocida o payload malformado →
 * excepcion → DLQ (patron order-ms §4.5).
 */
public final class OrderPaidEnvelope {

    private static final JsonMapper MAPPER = JsonMapper.builder().build();
    private static final java.util.Set<Integer> SUPPORTED_VERSIONS = java.util.Set.of(1, 2);

    private OrderPaidEnvelope() {
    }

    /** Evento que este consumidor no sabe procesar (version desconocida): DLQ, no crash. */
    public static final class UnsupportedEventException extends RuntimeException {
        public UnsupportedEventException(String message) {
            super(message);
        }
    }

    /** empty() = evento de otro tipo (OrderExpired…): ignorar con ack. */
    public static Optional<ProcessOrderPaidCommand> parse(String rawMessage) {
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

        List<ProcessOrderPaidCommand.Line> lines = new ArrayList<>();
        for (JsonNode line : payload.path("lines")) {
            lines.add(new ProcessOrderPaidCommand.Line(
                    text(line, "sku"),
                    text(line, "name"),
                    text(line, "type"),
                    line.path("quantity").asInt(),
                    amount(line.path("unitPrice")),
                    line.hasNonNull("digitalAssetRef") ? line.get("digitalAssetRef").asString() : null));
        }

        List<ProcessOrderPaidCommand.TaxLine> taxBreakdown = new ArrayList<>();
        for (JsonNode tax : payload.path("taxBreakdown")) {
            taxBreakdown.add(new ProcessOrderPaidCommand.TaxLine(
                    tax.path("ratePct").decimalValue(),
                    amount(tax.path("base")),
                    amount(tax.path("tax"))));
        }

        // Bloque opcional de v2; ausente en v1 y en pedidos sin cupon → null.
        ProcessOrderPaidCommand.Discount discount = null;
        if (payload.hasNonNull("discount")) {
            JsonNode discountNode = payload.get("discount");
            discount = new ProcessOrderPaidCommand.Discount(
                    text(discountNode, "code"),
                    amount(discountNode.path("amount")));
        }

        return Optional.of(new ProcessOrderPaidCommand(
                eventId,
                UUID.fromString(text(payload, "orderId")),
                UUID.fromString(text(payload, "userId")),
                Instant.parse(text(payload, "paidAt")),
                amount(payload.path("total")),
                amount(payload.path("taxTotal")),
                taxBreakdown,
                discount,
                lines));
    }

    private static ProcessOrderPaidCommand.Amount amount(JsonNode node) {
        return new ProcessOrderPaidCommand.Amount(
                node.path("amount").decimalValue(),
                text(node, "currency"));
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node.path(field);
        if (value.isMissingNode() || value.isNull()) {
            throw new IllegalArgumentException("Campo obligatorio ausente en el evento: " + field);
        }
        return value.asString();
    }
}
