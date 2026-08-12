package es.ugarrio.arqui.order.application.checkout.usecase;

import es.ugarrio.arqui.order.application.checkout.command.CheckoutCommand;
import es.ugarrio.arqui.order.application.port.in.checkout.CheckoutUseCase;
import es.ugarrio.arqui.order.application.port.in.promotion.RedeemCouponUseCase;
import es.ugarrio.arqui.order.application.port.out.cart.CartRepository;
import es.ugarrio.arqui.order.application.port.out.persistence.OrderRepository;
import es.ugarrio.arqui.order.application.port.out.persistence.ProductReplicaRepository;
import es.ugarrio.arqui.order.application.port.out.persistence.StockItemRepository;
import es.ugarrio.arqui.order.application.port.out.persistence.StockMovementRepository;
import es.ugarrio.arqui.order.domain.cart.Cart;
import es.ugarrio.arqui.order.domain.cart.CartLine;
import es.ugarrio.arqui.order.domain.exception.InvalidOrderDataException;
import es.ugarrio.arqui.order.domain.exception.ProductNotPurchasableException;
import es.ugarrio.arqui.order.domain.exception.StockItemNotFoundException;
import es.ugarrio.arqui.order.domain.order.AppliedDiscount;
import es.ugarrio.arqui.order.domain.order.Order;
import es.ugarrio.arqui.order.domain.order.OrderLine;
import es.ugarrio.arqui.order.domain.order.ShippingAddress;
import es.ugarrio.arqui.order.domain.replica.ProductReplica;
import es.ugarrio.arqui.order.domain.shared.Money;
import es.ugarrio.arqui.order.domain.shared.OrderId;
import es.ugarrio.arqui.order.domain.shared.ProductType;
import es.ugarrio.arqui.order.domain.stock.StockItem;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import lombok.extern.slf4j.Slf4j;

/**
 * UC-05, la transacción central. TODO ESTO en una sola transacción local (bootstrap la abre):
 * relee carrito → valida líneas (I-16) → snapshot por línea (I-2) → reserva stock físico
 * bajo lock pesimista (I-6/I-7) → Order en PENDING_PAYMENT. El vaciado del carrito es
 * efecto posterior no transaccional (el adapter Redis lo difiere a after-commit).
 *
 * I-14 (idempotencia): si (userId, idempotencyKey) ya tiene pedido, se devuelve ESE — no
 * se crea otro. El unique constraint en BD es la última línea de defensa ante la carrera.
 */
@Slf4j
public class CheckoutUseCaseImpl implements CheckoutUseCase {

    private static final String CURRENCY = "EUR";

    private final OrderRepository orderRepository;
    private final CartRepository cartRepository;
    private final ProductReplicaRepository productReplicaRepository;
    private final StockItemRepository stockItemRepository;
    private final StockMovementRepository stockMovementRepository;
    private final RedeemCouponUseCase redeemCoupon;
    private final Duration paymentWindow;
    private final Clock clock;

    public CheckoutUseCaseImpl(OrderRepository orderRepository,
                               CartRepository cartRepository,
                               ProductReplicaRepository productReplicaRepository,
                               StockItemRepository stockItemRepository,
                               StockMovementRepository stockMovementRepository,
                               RedeemCouponUseCase redeemCoupon,
                               Duration paymentWindow,
                               Clock clock) {
        this.orderRepository = orderRepository;
        this.cartRepository = cartRepository;
        this.productReplicaRepository = productReplicaRepository;
        this.stockItemRepository = stockItemRepository;
        this.stockMovementRepository = stockMovementRepository;
        this.redeemCoupon = redeemCoupon;
        this.paymentWindow = paymentWindow;
        this.clock = clock;
    }

    @Override
    public Order execute(CheckoutCommand command) {
        // I-14: reenvío con la misma clave → mismo pedido, sin crear otro.
        var existing = orderRepository.findByUserIdAndIdempotencyKey(command.userId(), command.idempotencyKey());
        if (existing.isPresent()) {
            log.info("Checkout idempotente: pedido {} ya existente, devuelto sin crear otro", existing.get().id().value());
            return existing.get();
        }

        // Fase 2: cartId = userId (A-1'). Cuando exista el carrito anónimo, el comando
        // traerá el cartId y esta línea es lo único que cambia.
        var cartId = command.userId().toString();
        var cart = cartRepository.findById(cartId)
                .orElseThrow(() -> new InvalidOrderDataException("El carrito está vacío"));
        if (cart.isEmpty()) {
            throw new InvalidOrderDataException("El carrito está vacío");
        }

        var lines = buildOrderLines(cart);
        boolean hasPhysical = lines.stream().anyMatch(OrderLine::isPhysical);
        var address = hasPhysical ? toShippingAddress(command.shippingAddress()) : null;

        var now = clock.instant();
        var orderId = OrderId.newId();

        // UC-18: canje del cupón anotado, ANTES de los locks de stock (orden global de
        // locks: cupón → stock, D-F4-2). Rechazo → CouponRejectedException → rollback total.
        var discount = redeemAnnotatedCoupon(cart, command.userId(), orderId, lines);

        var order = Order.checkout(orderId, command.userId(), lines, address,
                command.idempotencyKey(), now, paymentWindow, discount);

        reservePhysicalStock(order, now);

        var saved = orderRepository.save(order);
        cartRepository.delete(cartId); // adapter: diferido a after-commit
        String couponInfo = saved.discount() != null ? saved.discount().code() : "sin cupón";
        log.info("Pedido {} creado: {} líneas, total {} {}, cupón: {}",
                saved.id().value(), saved.lines().size(),
                saved.total().amount(), saved.total().currency(), couponInfo);
        return saved;
    }

    /**
     * Canjea el cupón anotado en el carrito (si lo hay) sobre el total BRUTO de las líneas
     * ya validadas. Devuelve el snapshot plano para el pedido (I-23) o null sin cupón.
     */
    private AppliedDiscount redeemAnnotatedCoupon(Cart cart, UUID userId, OrderId orderId,
                                                  List<OrderLine> lines) {
        if (cart.couponCode() == null) {
            return null;
        }
        var grossTotal = lines.stream().map(OrderLine::lineTotal)
                .reduce(Money.zero(CURRENCY), Money::plus);
        var redeemed = redeemCoupon.execute(cart.couponCode(), userId, orderId, grossTotal);
        return new AppliedDiscount(redeemed.code(), redeemed.type(), redeemed.value(),
                redeemed.amount());
    }

    /** Valida cada línea contra la réplica y toma el snapshot (I-2, I-16). Todo o nada. */
    private List<OrderLine> buildOrderLines(Cart cart) {
        var productIds = cart.lines().stream().map(CartLine::productId).toList();
        Map<UUID, ProductReplica> replicas = productReplicaRepository.findByIds(productIds).stream()
                .collect(Collectors.toMap(ProductReplica::productId, Function.identity()));

        var notPurchasable = new ArrayList<UUID>();
        var orderLines = new ArrayList<OrderLine>();
        for (var cartLine : cart.lines()) {
            var replica = replicas.get(cartLine.productId());
            if (replica == null || !replica.purchasable()) {
                notPurchasable.add(cartLine.productId());
                continue;
            }
            orderLines.add(new OrderLine(
                    replica.productId(), replica.sku(), replica.name(), replica.type(),
                    cartLine.quantity(),
                    Money.of(replica.price().amount(), replica.price().currency()),
                    replica.taxRateId(), replica.taxRatePct(),
                    replica.type() == ProductType.DIGITAL ? replica.digitalAssetRef() : null));
        }
        if (!notPurchasable.isEmpty()) {
            throw new ProductNotPurchasableException(notPurchasable); // el carrito NO se toca
        }
        return orderLines;
    }

    /**
     * Reserva las líneas físicas bajo lock pesimista, en orden ascendente de productId
     * para no interbloquear checkouts con productos cruzados (contrato del adapter).
     * Un fallo de stock lanza InsufficientStockException → rollback de toda la tx (I-6).
     */
    private void reservePhysicalStock(Order order, Instant now) {
        var physicalIds = order.physicalLines().stream()
                .map(OrderLine::productId)
                .sorted(Comparator.naturalOrder())
                .toList();
        if (physicalIds.isEmpty()) {
            return;
        }
        Map<UUID, StockItem> items = stockItemRepository.findByIdsLocking(physicalIds).stream()
                .collect(Collectors.toMap(StockItem::productId, Function.identity()));

        Instant reservationExpiry = order.expiresAt();
        for (var line : order.physicalLines()) {
            var item = items.get(line.productId());
            if (item == null) {
                throw new StockItemNotFoundException(line.productId());
            }
            item.reserve(order.id(), line.quantity(), reservationExpiry);
            stockItemRepository.save(item);
            stockMovementRepository.record(item.pullMovements()); // reserva no mueve on_hand: lista vacía
        }
    }

    private ShippingAddress toShippingAddress(CheckoutCommand.ShippingAddressData data) {
        if (data == null) {
            throw new InvalidOrderDataException("Un pedido con líneas físicas exige dirección de envío (I-9)");
        }
        return new ShippingAddress(data.recipient(), data.street(), data.line2(), data.postalCode(),
                data.city(), data.province(), data.countryCode(), data.phone());
    }
}
