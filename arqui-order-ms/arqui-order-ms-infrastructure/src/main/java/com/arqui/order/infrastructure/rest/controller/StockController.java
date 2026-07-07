package com.arqui.order.infrastructure.rest.controller;

import com.arqui.order.application.port.in.stock.ReceiveStockUseCase;
import com.arqui.order.application.stock.command.ReceiveStockCommand;
import com.arqui.order.domain.stock.StockItem;
import com.arqui.order.infrastructure.rest.AuthenticatedUser;
import com.arqui.order.infrastructure.rest.api.StockApi;
import com.arqui.order.infrastructure.rest.model.ReceiveStockRequest;
import com.arqui.order.infrastructure.rest.model.StockResponse;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * Superficie de stock (ROLE_ADMIN): entrada de mercancía (UC-10). El actor del movimiento
 * (I-11) es el userId del gestor autenticado (JWT sub). Implementa la interfaz generada.
 */
@RestController
public class StockController implements StockApi {

    private final ReceiveStockUseCase receiveStockUseCase;

    public StockController(ReceiveStockUseCase receiveStockUseCase) {
        this.receiveStockUseCase = receiveStockUseCase;
    }

    @Override
    public ResponseEntity<StockResponse> receiveStock(UUID productId, ReceiveStockRequest request) {
        var actor = AuthenticatedUser.currentUserId().toString();
        StockItem item = receiveStockUseCase.execute(new ReceiveStockCommand(
                productId, request.getQuantity(), request.getReference(), actor));
        var response = new StockResponse();
        response.setProductId(item.productId());
        response.setOnHand(item.onHand());
        response.setAvailable(item.available());
        return ResponseEntity.ok(response);
    }
}
