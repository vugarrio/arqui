package es.ugarrio.arqui.order.application.stock.command;

import java.util.UUID;

/** UC-10: entrada de mercancía. reference = albarán o motivo; actorId = gestor (I-11). */
public record ReceiveStockCommand(UUID productId, int quantity, String reference, String actorId) {
}
