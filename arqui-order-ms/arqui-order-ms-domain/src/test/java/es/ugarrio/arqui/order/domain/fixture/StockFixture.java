package es.ugarrio.arqui.order.domain.fixture;

import es.ugarrio.arqui.order.domain.stock.StockItem;

import java.time.Instant;
import java.util.UUID;

/** Fixtures de stock: un StockItem con existencias listas para reservar. */
public final class StockFixture {

    public static final Instant NOW = Instant.parse("2026-07-08T10:00:00Z");

    private StockFixture() {
    }

    /** StockItem recién registrado (on_hand = 0, A-9). */
    public static StockItem emptyStock() {
        return StockItem.register(UUID.randomUUID());
    }

    /** StockItem con on_hand = quantity tras una entrada del gestor. */
    public static StockItem stockWith(int onHand) {
        var item = StockItem.register(UUID.randomUUID());
        item.receive(onHand, "albaran-001", "gestor-1", NOW);
        item.pullMovements();
        return item;
    }
}
