package es.ugarrio.arqui.order.application.cart.usecase;

import es.ugarrio.arqui.order.application.cart.result.CartView;
import es.ugarrio.arqui.order.application.cart.usecase.support.CartViewProjector;
import es.ugarrio.arqui.order.application.port.in.cart.ApplyCartCouponUseCase;
import es.ugarrio.arqui.order.application.port.in.promotion.ValidateCouponUseCase;
import es.ugarrio.arqui.order.application.port.out.cart.CartRepository;
import es.ugarrio.arqui.order.application.port.out.persistence.ProductReplicaRepository;
import es.ugarrio.arqui.order.domain.cart.Cart;
import es.ugarrio.arqui.order.domain.cart.CartLine;
import es.ugarrio.arqui.order.domain.exception.CouponRejectedException;
import es.ugarrio.arqui.order.domain.replica.ProductReplica;
import es.ugarrio.arqui.order.domain.shared.Money;

import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import lombok.extern.slf4j.Slf4j;

/**
 * UC-16. La validación usa el total bruto de las líneas COMPRABLES (el mismo que proyecta
 * el carrito): anotar un cupón que hoy no vale sería sembrar un checkout roto. Si el cupón
 * deja de valer DESPUÉS de anotarlo, la proyección lo señaliza (validación perezosa) —
 * esta comprobación es cortesía de UX, el contrato lo da el canje del checkout.
 */
@Slf4j
public class ApplyCartCouponUseCaseImpl implements ApplyCartCouponUseCase {

    private static final String CURRENCY = "EUR";

    private final CartRepository cartRepository;
    private final ProductReplicaRepository productReplicaRepository;
    private final ValidateCouponUseCase validateCoupon;
    private final CartViewProjector projector;

    public ApplyCartCouponUseCaseImpl(CartRepository cartRepository,
                                      ProductReplicaRepository productReplicaRepository,
                                      ValidateCouponUseCase validateCoupon,
                                      CartViewProjector projector) {
        this.cartRepository = cartRepository;
        this.productReplicaRepository = productReplicaRepository;
        this.validateCoupon = validateCoupon;
        this.projector = projector;
    }

    @Override
    public CartView execute(String cartId, String code) {
        log.debug("[ApplyCartCoupon] IN  cartId={} code={}", cartId, code);

        var cart = cartRepository.findById(cartId).orElseGet(() -> Cart.empty(cartId));
        var grossTotal = purchasableGross(cart);

        var quote = validateCoupon.execute(code, UUID.fromString(cartId), grossTotal);
        if (!quote.applicable()) {
            throw new CouponRejectedException(quote.reasonCode(), quote.message());
        }
        cart.applyCoupon(quote.code()); // código ya normalizado por promotion
        cartRepository.save(cart);

        var view = projector.project(cart);
        log.info("[ApplyCartCoupon] Cupón {} aplicado al carrito {}", quote.code(), cartId);
        return view;
    }

    /** Total bruto de las líneas comprables — el mismo criterio que la proyección (UC-02). */
    private Money purchasableGross(Cart cart) {
        var productIds = cart.lines().stream().map(CartLine::productId).toList();
        var replicas = productReplicaRepository.findByIds(productIds).stream()
                .collect(Collectors.toMap(ProductReplica::productId, Function.identity()));
        var total = Money.zero(CURRENCY);
        for (var line : cart.lines()) {
            var replica = replicas.get(line.productId());
            if (replica != null && replica.purchasable()) {
                total = total.plus(replica.price().multiply(line.quantity()));
            }
        }
        return total;
    }
}
