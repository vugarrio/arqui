package es.ugarrio.arqui.order.application.replica.usecase;

import es.ugarrio.arqui.order.application.port.in.replica.ApplyProductEventUseCase;
import es.ugarrio.arqui.order.application.port.out.persistence.ProcessedEventRepository;
import es.ugarrio.arqui.order.application.port.out.persistence.ProductReplicaRepository;
import es.ugarrio.arqui.order.application.port.out.persistence.StockItemRepository;
import es.ugarrio.arqui.order.application.port.out.persistence.StockMovementRepository;
import es.ugarrio.arqui.order.application.replica.command.ProductEventData;
import es.ugarrio.arqui.order.application.replica.command.ProductEventData.PriceChangedData;
import es.ugarrio.arqui.order.application.replica.command.ProductEventData.ProductDiscontinuedData;
import es.ugarrio.arqui.order.application.replica.command.ProductEventData.ProductPublishedData;
import es.ugarrio.arqui.order.application.replica.command.ProductEventData.ProductSnapshotData;
import es.ugarrio.arqui.order.application.replica.command.ProductEventData.ProductUpdatedData;
import es.ugarrio.arqui.order.domain.replica.ProductReplica;
import es.ugarrio.arqui.order.domain.shared.Money;
import es.ugarrio.arqui.order.domain.shared.ProductType;
import es.ugarrio.arqui.order.domain.stock.StockItem;

/**
 * UC-11: mantiene la réplica local. PRIMER CONSUMIDOR REAL del monorepo — el patrón que
 * los demás copiarán:
 *
 *   1. Idempotencia por eventId contra processed_events (I-17), en la MISMA transacción
 *      que la mutación: markProcessedIfNew == false → reemisión → no-op total.
 *   2. switch EXHAUSTIVO sobre el sealed ProductEventData: un tipo nuevo rompe compilación.
 *   3. StockItem a 0 al publicarse un físico (A-9), idempotente (alta repetida = no-op).
 *
 * Fuera de este caso de uso (en el adapter, infra): deserialización, tolerancia de
 * versión (schemaVersion desconocida → DLQ) y la propia DLQ. Aquí solo llega lo válido.
 */
public class ApplyProductEventUseCaseImpl implements ApplyProductEventUseCase {

    private static final String CURRENCY = "EUR";

    private final ProductReplicaRepository productReplicaRepository;
    private final StockItemRepository stockItemRepository;
    private final StockMovementRepository stockMovementRepository;
    private final ProcessedEventRepository processedEventRepository;

    public ApplyProductEventUseCaseImpl(ProductReplicaRepository productReplicaRepository,
                                        StockItemRepository stockItemRepository,
                                        StockMovementRepository stockMovementRepository,
                                        ProcessedEventRepository processedEventRepository) {
        this.productReplicaRepository = productReplicaRepository;
        this.stockItemRepository = stockItemRepository;
        this.stockMovementRepository = stockMovementRepository;
        this.processedEventRepository = processedEventRepository;
    }

    @Override
    public void execute(ProductEventData event) {
        // I-17: si ya se procesó, reaplicar no duplica réplicas, ni stock items, ni precios.
        boolean isNew = processedEventRepository.markProcessedIfNew(event.eventId(), eventType(event));
        if (!isNew) {
            return;
        }

        switch (event) {
            case ProductPublishedData e -> onPublished(e);
            case ProductUpdatedData e -> productReplicaRepository.upsert(toReplica(e.snapshot()), e.occurredOn());
            case PriceChangedData e -> productReplicaRepository.updatePrice(
                    e.productId(), Money.of(e.newAmount(), e.currency()), e.occurredOn());
            case ProductDiscontinuedData e -> productReplicaRepository.markDiscontinued(
                    e.productId(), e.occurredOn());
        }
    }

    private void onPublished(ProductPublishedData e) {
        var snapshot = e.snapshot();
        productReplicaRepository.upsert(toReplica(snapshot), e.occurredOn());
        // A-9: físico nace con StockItem a 0 (existe pero no comprable hasta reposición).
        if (snapshot.type() == ProductType.PHYSICAL
                && stockItemRepository.findById(snapshot.productId()).isEmpty()) {
            StockItem item = StockItem.register(snapshot.productId());
            stockItemRepository.save(item);
            stockMovementRepository.record(item.pullMovements()); // alta sin movimiento: lista vacía
        }
    }

    private ProductReplica toReplica(ProductSnapshotData s) {
        return new ProductReplica(
                s.productId(), s.sku(), s.name(), s.type(),
                Money.of(s.priceAmount(), s.priceCurrency() != null ? s.priceCurrency() : CURRENCY),
                s.taxRateId(),
                null, // taxRatePct: lo resuelve el adapter con join a md_tax_rate al leer
                s.mainImageUrl(), s.digitalAssetRef(),
                true); // comprable al publicar/actualizar; ProductDiscontinued lo baja
    }

    private String eventType(ProductEventData event) {
        return switch (event) {
            case ProductPublishedData e -> "ProductPublished";
            case ProductUpdatedData e -> "ProductUpdated";
            case PriceChangedData e -> "PriceChanged";
            case ProductDiscontinuedData e -> "ProductDiscontinued";
        };
    }
}
