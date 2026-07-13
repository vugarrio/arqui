package com.arqui.order.infrastructure.rest.controller;

import com.arqui.order.application.port.in.stock.GetStockLevelsUseCase;
import com.arqui.order.application.port.in.stock.ReceiveStockUseCase;
import com.arqui.order.application.stock.command.ReceiveStockCommand;
import com.arqui.order.domain.stock.StockItem;
import com.arqui.order.infrastructure.rest.AuthenticatedUser;
import com.arqui.order.infrastructure.rest.api.StockApi;
import com.arqui.order.infrastructure.rest.model.ReceiveStockRequest;
import com.arqui.order.infrastructure.rest.model.StockResponse;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/**
 * Superficie de stock (ROLE_ADMIN): entrada de mercancía (UC-10) y consulta batch para el
 * CMS (fase 4). El actor del movimiento (I-11) es el userId del gestor autenticado
 * (JWT sub). Implementa la interfaz generada.
 */
@RestController
public class StockController implements StockApi {

    private final ReceiveStockUseCase receiveStockUseCase;
    private final GetStockLevelsUseCase getStockLevelsUseCase;

    public StockController(ReceiveStockUseCase receiveStockUseCase,
                           GetStockLevelsUseCase getStockLevelsUseCase) {
        this.receiveStockUseCase = receiveStockUseCase;
        this.getStockLevelsUseCase = getStockLevelsUseCase;
    }

    @Override
    public ResponseEntity<StockResponse> receiveStock(UUID productId, ReceiveStockRequest request) {
        var actor = AuthenticatedUser.currentUserId().toString();
        StockItem item = receiveStockUseCase.execute(new ReceiveStockCommand(
                productId, request.getQuantity(), request.getReference(), actor));
        return ResponseEntity.ok(toStockResponse(item));
    }

    @Override
    public ResponseEntity<List<StockResponse>> listStockLevels(List<UUID> productIds) {
        var levels = getStockLevelsUseCase.execute(productIds).stream()
                .map(StockController::toStockResponse)
                .toList();
        return ResponseEntity.ok(levels);
    }

    private static StockResponse toStockResponse(StockItem item) {
        var response = new StockResponse();
        response.setProductId(item.productId());
        response.setOnHand(item.onHand());
        response.setAvailable(item.available());
        return response;
    }
}
