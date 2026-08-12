package es.ugarrio.arqui.order.application.cart.usecase.support;

import es.ugarrio.arqui.order.application.cart.result.CartView;
import es.ugarrio.arqui.order.application.port.in.promotion.ValidateCouponUseCase;
import es.ugarrio.arqui.order.application.port.out.persistence.ProductReplicaRepository;
import es.ugarrio.arqui.order.domain.cart.Cart;
import es.ugarrio.arqui.order.domain.cart.CartLine;
import es.ugarrio.arqui.order.domain.replica.ProductReplica;
import es.ugarrio.arqui.order.domain.shared.Money;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Proyecta un {@link Cart} (solo productId + cantidad) a {@link CartView} usando el precio
 * VIVO de la réplica (UC-02): el carrito no congela precios. Las líneas no comprables se
 * señalizan (purchasable = false) y NO suman al total — validación perezosa (flujo 2e).
 *
 * No es un caso de uso: es colaborador compartido por los de carrito. Se declara como bean
 * en bootstrap igual que los UseCaseImpl.
 */
public class CartViewProjector {

    private static final String CURRENCY = "EUR";

    private final ProductReplicaRepository productReplicaRepository;
    private final ValidateCouponUseCase validateCoupon;

    public CartViewProjector(ProductReplicaRepository productReplicaRepository,
                             ValidateCouponUseCase validateCoupon) {
        this.productReplicaRepository = productReplicaRepository;
        this.validateCoupon = validateCoupon;
    }

    public CartView project(Cart cart) {
        var productIds = cart.lines().stream().map(CartLine::productId).toList();
        Map<java.util.UUID, ProductReplica> replicas = productReplicaRepository.findByIds(productIds)
                .stream()
                .collect(Collectors.toMap(ProductReplica::productId, Function.identity()));

        var viewLines = new java.util.ArrayList<CartView.Line>();
        var total = Money.zero(CURRENCY);
        for (var line : cart.lines()) {
            var replica = replicas.get(line.productId());
            if (replica == null) {
                // La réplica ya no tiene el producto: se muestra como no comprable, sin datos de precio.
                viewLines.add(new CartView.Line(line.productId(), "", "", line.quantity(),
                        null, null, null, false));
                continue;
            }
            boolean purchasable = replica.purchasable();
            var lineTotal = replica.price().multiply(line.quantity());
            if (purchasable) {
                total = total.plus(lineTotal);
            }
            viewLines.add(new CartView.Line(line.productId(), replica.sku(), replica.name(),
                    line.quantity(), replica.price(), lineTotal, replica.mainImageUrl(), purchasable));
        }
        return new CartView(cart.cartId(), List.copyOf(viewLines), total, couponBlock(cart, total));
    }

    /**
     * Revalida el cupón anotado en CADA proyección (validación perezosa, analysis §2b):
     * el cliente ve el descuento vigente, no uno congelado al anotar. El userId sale del
     * cartId (= userId en fase 2, A-1'; cuando llegue el carrito anónimo esto se revisita).
     */
    private CartView.Coupon couponBlock(Cart cart, Money grossTotal) {
        if (cart.couponCode() == null) {
            return null;
        }
        var quote = validateCoupon.execute(cart.couponCode(),
                java.util.UUID.fromString(cart.cartId()), grossTotal);
        if (!quote.applicable()) {
            return new CartView.Coupon(quote.code(), false, quote.reasonCode(), quote.message(),
                    quote.minimumRequired(), null, null);
        }
        return new CartView.Coupon(quote.code(), true, null, null, null,
                quote.discountAmount(), grossTotal.minus(quote.discountAmount()));
    }
}
