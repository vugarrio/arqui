package es.ugarrio.arqui.order.application.port.in.cart;

/** UC-04: vaciar carrito explícito (además del vaciado automático post-checkout). */
public interface ClearCartUseCase {

    void execute(String cartId);
}
