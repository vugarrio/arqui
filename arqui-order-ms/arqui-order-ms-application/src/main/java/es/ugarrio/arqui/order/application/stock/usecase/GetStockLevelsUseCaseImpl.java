package es.ugarrio.arqui.order.application.stock.usecase;

import es.ugarrio.arqui.order.application.port.in.stock.GetStockLevelsUseCase;
import es.ugarrio.arqui.order.application.port.out.persistence.StockItemRepository;
import es.ugarrio.arqui.order.domain.stock.StockItem;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

public class GetStockLevelsUseCaseImpl implements GetStockLevelsUseCase {

    private final StockItemRepository stockItemRepository;

    public GetStockLevelsUseCaseImpl(StockItemRepository stockItemRepository) {
        this.stockItemRepository = stockItemRepository;
    }

    @Override
    public List<StockItem> execute(Collection<UUID> productIds) {
        if (productIds == null || productIds.isEmpty()) {
            return List.of();
        }
        return stockItemRepository.findByIds(productIds);
    }
}
