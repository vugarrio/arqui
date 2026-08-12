package es.ugarrio.arqui.order.infrastructure.rest.controller;

import es.ugarrio.arqui.order.application.cart.command.AddItemToCartCommand;
import es.ugarrio.arqui.order.application.cart.command.ChangeCartLineQuantityCommand;
import es.ugarrio.arqui.order.application.cart.command.RemoveCartLineCommand;
import es.ugarrio.arqui.order.application.port.in.cart.AddItemToCartUseCase;
import es.ugarrio.arqui.order.application.port.in.cart.ApplyCartCouponUseCase;
import es.ugarrio.arqui.order.application.port.in.cart.ChangeCartLineQuantityUseCase;
import es.ugarrio.arqui.order.application.port.in.cart.ClearCartUseCase;
import es.ugarrio.arqui.order.application.port.in.cart.GetCartUseCase;
import es.ugarrio.arqui.order.application.port.in.cart.RemoveCartCouponUseCase;
import es.ugarrio.arqui.order.application.port.in.cart.RemoveCartLineUseCase;
import es.ugarrio.arqui.platform.security.CurrentUser;
import es.ugarrio.arqui.order.infrastructure.rest.api.CartApi;
import es.ugarrio.arqui.order.infrastructure.rest.mapper.OrderRestMapper;
import es.ugarrio.arqui.order.infrastructure.rest.model.AddItemRequest;
import es.ugarrio.arqui.order.infrastructure.rest.model.ApplyCouponRequest;
import es.ugarrio.arqui.order.infrastructure.rest.model.CartResponse;
import es.ugarrio.arqui.order.infrastructure.rest.model.ChangeQuantityRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * Superficie carrito (ROLE_USER). cartId = userId del JWT (el cliente no lo envía).
 * Implementa la interfaz generada (API-first) e invoca los ports in directamente — sin
 * mediator ni bus de comandos (decisión PO 2026-07-06).
 */
@RestController
public class CartController implements CartApi {

    private final GetCartUseCase getCartUseCase;
    private final AddItemToCartUseCase addItemToCartUseCase;
    private final ChangeCartLineQuantityUseCase changeCartLineQuantityUseCase;
    private final RemoveCartLineUseCase removeCartLineUseCase;
    private final ClearCartUseCase clearCartUseCase;
    private final ApplyCartCouponUseCase applyCartCouponUseCase;
    private final RemoveCartCouponUseCase removeCartCouponUseCase;

    public CartController(GetCartUseCase getCartUseCase,
                          AddItemToCartUseCase addItemToCartUseCase,
                          ChangeCartLineQuantityUseCase changeCartLineQuantityUseCase,
                          RemoveCartLineUseCase removeCartLineUseCase,
                          ClearCartUseCase clearCartUseCase,
                          ApplyCartCouponUseCase applyCartCouponUseCase,
                          RemoveCartCouponUseCase removeCartCouponUseCase) {
        this.getCartUseCase = getCartUseCase;
        this.addItemToCartUseCase = addItemToCartUseCase;
        this.changeCartLineQuantityUseCase = changeCartLineQuantityUseCase;
        this.removeCartLineUseCase = removeCartLineUseCase;
        this.clearCartUseCase = clearCartUseCase;
        this.applyCartCouponUseCase = applyCartCouponUseCase;
        this.removeCartCouponUseCase = removeCartCouponUseCase;
    }

    @Override
    public ResponseEntity<CartResponse> getCart() {
        var view = getCartUseCase.execute(cartId());
        return ResponseEntity.ok(OrderRestMapper.toCartResponse(view));
    }

    @Override
    public ResponseEntity<CartResponse> addItemToCart(AddItemRequest request) {
        var view = addItemToCartUseCase.execute(
                new AddItemToCartCommand(cartId(), request.getProductId(), request.getQuantity()));
        return ResponseEntity.ok(OrderRestMapper.toCartResponse(view));
    }

    @Override
    public ResponseEntity<CartResponse> changeCartLineQuantity(UUID productId, ChangeQuantityRequest request) {
        var view = changeCartLineQuantityUseCase.execute(
                new ChangeCartLineQuantityCommand(cartId(), productId, request.getQuantity()));
        return ResponseEntity.ok(OrderRestMapper.toCartResponse(view));
    }

    @Override
    public ResponseEntity<CartResponse> removeCartLine(UUID productId) {
        var view = removeCartLineUseCase.execute(new RemoveCartLineCommand(cartId(), productId));
        return ResponseEntity.ok(OrderRestMapper.toCartResponse(view));
    }

    @Override
    public ResponseEntity<Void> clearCart() {
        clearCartUseCase.execute(cartId());
        return ResponseEntity.noContent().build();
    }

    @Override
    public ResponseEntity<CartResponse> applyCoupon(ApplyCouponRequest request) {
        var view = applyCartCouponUseCase.execute(cartId(), request.getCode());
        return ResponseEntity.ok(OrderRestMapper.toCartResponse(view));
    }

    @Override
    public ResponseEntity<CartResponse> removeCoupon() {
        var view = removeCartCouponUseCase.execute(cartId());
        return ResponseEntity.ok(OrderRestMapper.toCartResponse(view));
    }

    private static String cartId() {
        return CurrentUser.fromContext().userId().toString();
    }
}
