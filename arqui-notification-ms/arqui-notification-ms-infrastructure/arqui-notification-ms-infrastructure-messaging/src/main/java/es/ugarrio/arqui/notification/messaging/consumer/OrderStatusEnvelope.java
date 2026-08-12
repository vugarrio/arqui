package es.ugarrio.arqui.notification.messaging.consumer;

import es.ugarrio.arqui.notification.usecase.ProcessOrderStatusCommand;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * Parser explicito de OrderShipped/OrderDelivered v1 (fase 5) → ProcessOrderStatusCommand
 * (Jackson 3, tools.jackson). Mismo patron que OrderPaidEnvelope: a mano contra el
 * Published Language de order-ms (arqui-order-ms/contracts/order-shipped.v1 y
 * order-delivered.v1), no por binding.
 *
 * El topic tambien lleva OrderPaid/OrderExpired: NO nos incumben → Optional.empty()
 * (se ackea sin procesar, sin DLQ — no es un error). schemaVersion desconocida o payload
 * malformado → excepcion → DLQ (patron order-ms §4.5).
 *
 * occurredOn del command = shippedAt/deliveredAt del payload (el instante de negocio
 * del hito, no el occurredOn tecnico del envelope).
 */
public final class OrderStatusEnvelope {

    private static final JsonMapper MAPPER = JsonMapper.builder().build();

    private OrderStatusEnvelope() {
    }

    /** Evento que este consumidor no sabe procesar (version desconocida): DLQ, no crash. */
    public static final class UnsupportedEventException extends RuntimeException {
        public UnsupportedEventException(String message) {
            super(message);
        }
    }

    /** empty() = evento de otro tipo (OrderPaid, OrderExpired…): ignorar con ack. */
    public static Optional<ProcessOrderStatusCommand> parse(String rawMessage) {
        JsonNode root = MAPPER.readTree(rawMessage);
        String eventType = text(root, "eventType");
        var milestone = switch (eventType) {
            case "OrderShipped" -> ProcessOrderStatusCommand.Milestone.SHIPPED;
            case "OrderDelivered" -> ProcessOrderStatusCommand.Milestone.DELIVERED;
            default -> null;
        };
        if (milestone == null) {
            return Optional.empty();
        }

        int schemaVersion = root.path("schemaVersion").asInt(-1);
        if (schemaVersion != 1) {
            throw new UnsupportedEventException(
                    "schemaVersion no soportada para " + eventType + ": " + schemaVersion);
        }

        JsonNode payload = root.path("payload");
        String occurredOnField = milestone == ProcessOrderStatusCommand.Milestone.SHIPPED
                ? "shippedAt" : "deliveredAt";

        return Optional.of(new ProcessOrderStatusCommand(
                UUID.fromString(text(root, "eventId")),
                UUID.fromString(text(payload, "orderId")),
                UUID.fromString(text(payload, "userId")),
                Instant.parse(text(payload, occurredOnField)),
                milestone));
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node.path(field);
        if (value.isMissingNode() || value.isNull()) {
            throw new IllegalArgumentException("Campo obligatorio ausente en el evento: " + field);
        }
        return value.asString();
    }
}
