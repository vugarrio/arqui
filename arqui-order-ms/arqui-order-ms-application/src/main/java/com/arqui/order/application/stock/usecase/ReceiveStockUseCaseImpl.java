package com.arqui.order.application.stock.usecase;

import com.arqui.order.application.port.in.stock.ReceiveStockUseCase;
import com.arqui.order.application.port.out.persistence.StockItemRepository;
import com.arqui.order.application.port.out.persistence.StockMovementRepository;
import com.arqui.order.application.stock.command.ReceiveStockCommand;
import com.arqui.order.domain.exception.StockItemNotFoundException;
import com.arqui.order.domain.stock.StockItem;

import java.time.Clock;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * UC-10: entrada de mercancía (gestor). Bajo lock pesimista (una entrada y una reserva
 * concurrentes no deben pisarse el on_hand). Deja movimiento auditado (I-11).
 */
public class ReceiveStockUseCaseImpl implements ReceiveStockUseCase {

    private static final Logger log = LoggerFactory.getLogger(ReceiveStockUseCaseImpl.class);

    private final StockItemRepository stockItemRepository;
    private final StockMovementRepository stockMovementRepository;
    private final Clock clock;

    public ReceiveStockUseCaseImpl(StockItemRepository stockItemRepository,
                                   StockMovementRepository stockMovementRepository,
                                   Clock clock) {
        this.stockItemRepository = stockItemRepository;
        this.stockMovementRepository = stockMovementRepository;
        this.clock = clock;
    }

    @Override
    public StockItem execute(ReceiveStockCommand command) {
        var item = stockItemRepository.findByIdLocking(command.productId())
                .orElseThrow(() -> new StockItemNotFoundException(command.productId()));

        item.receive(command.quantity(), command.reference(), command.actorId(), clock.instant());
        var saved = stockItemRepository.save(item);
        stockMovementRepository.record(item.pullMovements());
        log.info("Stock de {} recibido: +{} unidades (ref {}), on_hand ahora {}",
                saved.productId(), command.quantity(), command.reference(), saved.onHand());
        return saved;
    }
}
