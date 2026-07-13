package com.arqui.order.application.stock.usecase;

import com.arqui.order.application.port.in.stock.GetStockLevelsUseCase;
import com.arqui.order.application.port.out.persistence.StockItemRepository;
import com.arqui.order.domain.stock.StockItem;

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
