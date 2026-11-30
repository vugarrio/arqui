package es.ugarrio.arqui.order.bootstrap.config;

import es.ugarrio.arqui.order.application.cart.usecase.AddItemToCartUseCaseImpl;
import es.ugarrio.arqui.order.application.cart.usecase.ChangeCartLineQuantityUseCaseImpl;
import es.ugarrio.arqui.order.application.cart.usecase.ClearCartUseCaseImpl;
import es.ugarrio.arqui.order.application.cart.usecase.GetCartUseCaseImpl;
import es.ugarrio.arqui.order.application.cart.usecase.RemoveCartLineUseCaseImpl;
import es.ugarrio.arqui.order.application.cart.usecase.support.CartViewProjector;
import es.ugarrio.arqui.order.application.checkout.usecase.CheckoutUseCaseImpl;
import es.ugarrio.arqui.order.application.order.usecase.DeliverOrderUseCaseImpl;
import es.ugarrio.arqui.order.application.order.usecase.ExpireOrderUseCaseImpl;
import es.ugarrio.arqui.order.application.order.usecase.FindOrdersDueForExpirationUseCaseImpl;
import es.ugarrio.arqui.order.application.order.usecase.GetOrderAdminUseCaseImpl;
import es.ugarrio.arqui.order.application.order.usecase.GetOrderUseCaseImpl;
import es.ugarrio.arqui.order.application.order.usecase.HandlePaymentOutcomeUseCaseImpl;
import es.ugarrio.arqui.order.application.order.usecase.ListMyOrdersUseCaseImpl;
import es.ugarrio.arqui.order.application.order.usecase.ListOrdersAdminUseCaseImpl;
import es.ugarrio.arqui.order.application.order.usecase.ShipOrderUseCaseImpl;
import es.ugarrio.arqui.order.application.payment.usecase.AbandonInFlightPaymentUseCaseImpl;
import es.ugarrio.arqui.order.application.payment.usecase.HandleBankCallbackUseCaseImpl;
import es.ugarrio.arqui.order.application.payment.usecase.StartPaymentUseCaseImpl;
import es.ugarrio.arqui.order.application.cart.usecase.ApplyCartCouponUseCaseImpl;
import es.ugarrio.arqui.order.application.cart.usecase.RemoveCartCouponUseCaseImpl;
import es.ugarrio.arqui.order.application.port.in.cart.AddItemToCartUseCase;
import es.ugarrio.arqui.order.application.port.in.cart.ApplyCartCouponUseCase;
import es.ugarrio.arqui.order.application.port.in.cart.ChangeCartLineQuantityUseCase;
import es.ugarrio.arqui.order.application.port.in.cart.ClearCartUseCase;
import es.ugarrio.arqui.order.application.port.in.cart.GetCartUseCase;
import es.ugarrio.arqui.order.application.port.in.cart.RemoveCartCouponUseCase;
import es.ugarrio.arqui.order.application.port.in.cart.RemoveCartLineUseCase;
import es.ugarrio.arqui.order.application.port.in.checkout.CheckoutUseCase;
import es.ugarrio.arqui.order.application.port.in.promotion.CreateCouponUseCase;
import es.ugarrio.arqui.order.application.port.in.promotion.DeactivateCouponUseCase;
import es.ugarrio.arqui.order.application.port.in.promotion.ListCouponsUseCase;
import es.ugarrio.arqui.order.application.port.in.promotion.RedeemCouponUseCase;
import es.ugarrio.arqui.order.application.port.in.promotion.ResolveCouponRedemptionUseCase;
import es.ugarrio.arqui.order.application.port.in.promotion.ValidateCouponUseCase;
import es.ugarrio.arqui.order.application.port.out.promotion.CouponRedemptionRepository;
import es.ugarrio.arqui.order.application.port.out.promotion.CouponRepository;
import es.ugarrio.arqui.order.application.promotion.usecase.CreateCouponUseCaseImpl;
import es.ugarrio.arqui.order.application.promotion.usecase.DeactivateCouponUseCaseImpl;
import es.ugarrio.arqui.order.application.promotion.usecase.ListCouponsUseCaseImpl;
import es.ugarrio.arqui.order.application.promotion.usecase.RedeemCouponUseCaseImpl;
import es.ugarrio.arqui.order.application.promotion.usecase.ResolveCouponRedemptionUseCaseImpl;
import es.ugarrio.arqui.order.application.promotion.usecase.ValidateCouponUseCaseImpl;
import es.ugarrio.arqui.order.application.port.in.order.DeliverOrderUseCase;
import es.ugarrio.arqui.order.application.port.in.order.ExpireOrderUseCase;
import es.ugarrio.arqui.order.application.port.in.order.FindOrdersDueForExpirationUseCase;
import es.ugarrio.arqui.order.application.port.in.order.GetOrderAdminUseCase;
import es.ugarrio.arqui.order.application.port.in.order.GetOrderUseCase;
import es.ugarrio.arqui.order.application.port.in.order.HandlePaymentOutcomeUseCase;
import es.ugarrio.arqui.order.application.port.in.order.ListMyOrdersUseCase;
import es.ugarrio.arqui.order.application.port.in.order.ListOrdersAdminUseCase;
import es.ugarrio.arqui.order.application.port.in.order.ShipOrderUseCase;
import es.ugarrio.arqui.order.application.port.in.payment.AbandonInFlightPaymentUseCase;
import es.ugarrio.arqui.order.application.port.in.payment.HandleBankCallbackUseCase;
import es.ugarrio.arqui.order.application.port.in.payment.StartPaymentUseCase;
import es.ugarrio.arqui.order.application.port.in.replica.ApplyProductEventUseCase;
import es.ugarrio.arqui.order.application.port.in.stock.GetStockLevelsUseCase;
import es.ugarrio.arqui.order.application.port.in.stock.ReceiveStockUseCase;
import es.ugarrio.arqui.order.application.port.out.cart.CartRepository;
import es.ugarrio.arqui.order.application.port.out.messaging.OrderEventPublisher;
import es.ugarrio.arqui.order.application.port.out.payment.BankPaymentGateway;
import es.ugarrio.arqui.order.application.port.out.persistence.OrderRepository;
import es.ugarrio.arqui.order.application.port.out.persistence.PaymentIntentRepository;
import es.ugarrio.arqui.order.application.port.out.persistence.ProcessedEventRepository;
import es.ugarrio.arqui.order.application.port.out.persistence.ProductReplicaRepository;
import es.ugarrio.arqui.order.application.port.out.persistence.StockItemRepository;
import es.ugarrio.arqui.order.application.port.out.persistence.StockMovementRepository;
import es.ugarrio.arqui.order.application.replica.usecase.ApplyProductEventUseCaseImpl;
import es.ugarrio.arqui.order.application.stock.usecase.GetStockLevelsUseCaseImpl;
import es.ugarrio.arqui.order.application.stock.usecase.ReceiveStockUseCaseImpl;
import es.ugarrio.arqui.order.infrastructure.client.payment.HmacSigner;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.interceptor.DefaultTransactionAttribute;
import org.springframework.transaction.interceptor.MatchAlwaysTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;

import java.time.Clock;
import java.time.Duration;

/**
 * Composition root: los XxxUseCaseImpl de application no llevan @Service ni
 * @Transactional — aquí se declaran como beans y aquí se les pone la FRONTERA
 * TRANSACCIONAL. Fronteras críticas (mismo commit agregado + outbox, decisión 2 del diseño):
 * CheckoutUseCase, HandlePaymentOutcomeUseCase, HandleBankCallbackUseCase (misma tx física
 * con el anterior), ExpireOrderUseCase, ApplyProductEventUseCase.
 *
 * El carrito (Redis) NO tiene tx SQL: sus use cases se declaran sin proxy transaccional —
 * el delete diferido a after-commit del checkout lo gestiona el adapter Redis.
 */
@Configuration
public class BeanConfiguration {

    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }

    /** Ventana de pago (decisión de negocio 1 del PO); configurable por order.payment.window. */
    @Bean
    public Duration paymentWindow(@Value("${order.payment.window:PT15M}") Duration window) {
        return window;
    }

    @Bean
    public HmacSigner bankHmacSigner(@Value("${order.bank.hmac-secret}") String secret) {
        return new HmacSigner(secret);
    }

    @Bean
    public org.springframework.web.client.RestClient.Builder restClientBuilder() {
        return org.springframework.web.client.RestClient.builder();
    }

    // ------------------------------------------------------- carrito (sin tx SQL)

    @Bean
    public CartViewProjector cartViewProjector(ProductReplicaRepository productReplicaRepository,
                                               ValidateCouponUseCase validateCouponUseCase) {
        return new CartViewProjector(productReplicaRepository, validateCouponUseCase);
    }

    @Bean
    public GetCartUseCase getCartUseCase(CartRepository cartRepository, CartViewProjector projector) {
        return new GetCartUseCaseImpl(cartRepository, projector);
    }

    @Bean
    public AddItemToCartUseCase addItemToCartUseCase(CartRepository cartRepository,
                                                     ProductReplicaRepository productReplicaRepository,
                                                     CartViewProjector projector, Clock clock) {
        return new AddItemToCartUseCaseImpl(cartRepository, productReplicaRepository, projector, clock);
    }

    @Bean
    public ChangeCartLineQuantityUseCase changeCartLineQuantityUseCase(CartRepository cartRepository,
                                                                       CartViewProjector projector) {
        return new ChangeCartLineQuantityUseCaseImpl(cartRepository, projector);
    }

    @Bean
    public RemoveCartLineUseCase removeCartLineUseCase(CartRepository cartRepository, CartViewProjector projector) {
        return new RemoveCartLineUseCaseImpl(cartRepository, projector);
    }

    @Bean
    public ClearCartUseCase clearCartUseCase(CartRepository cartRepository) {
        return new ClearCartUseCaseImpl(cartRepository);
    }

    @Bean
    public ApplyCartCouponUseCase applyCartCouponUseCase(CartRepository cartRepository,
                                                         ProductReplicaRepository productReplicaRepository,
                                                         ValidateCouponUseCase validateCouponUseCase,
                                                         CartViewProjector projector) {
        return new ApplyCartCouponUseCaseImpl(cartRepository, productReplicaRepository,
                validateCouponUseCase, projector);
    }

    @Bean
    public RemoveCartCouponUseCase removeCartCouponUseCase(CartRepository cartRepository,
                                                           CartViewProjector projector) {
        return new RemoveCartCouponUseCaseImpl(cartRepository, projector);
    }

    // ------------------------------------------------- checkout (tx central, I-6)

    @Bean
    public CheckoutUseCase checkoutUseCase(OrderRepository orderRepository,
                                           CartRepository cartRepository,
                                           ProductReplicaRepository productReplicaRepository,
                                           StockItemRepository stockItemRepository,
                                           StockMovementRepository stockMovementRepository,
                                           RedeemCouponUseCase redeemCouponUseCase,
                                           Duration paymentWindow, Clock clock,
                                           PlatformTransactionManager tx) {
        return transactional(new CheckoutUseCaseImpl(orderRepository, cartRepository,
                productReplicaRepository, stockItemRepository, stockMovementRepository,
                redeemCouponUseCase, paymentWindow, clock),
                CheckoutUseCase.class, tx);
    }

    // ------------------------------------------------------- pedido (consultas + desenlaces)

    @Bean
    public GetOrderUseCase getOrderUseCase(OrderRepository orderRepository) {
        return new GetOrderUseCaseImpl(orderRepository);
    }

    @Bean
    public ListMyOrdersUseCase listMyOrdersUseCase(OrderRepository orderRepository) {
        return new ListMyOrdersUseCaseImpl(orderRepository);
    }

    // ------------------------------------------------------- backoffice (fase 4)

    @Bean
    public ListOrdersAdminUseCase listOrdersAdminUseCase(OrderRepository orderRepository) {
        // Lectura pura: sin proxy transaccional, como ListMyOrders.
        return new ListOrdersAdminUseCaseImpl(orderRepository);
    }

    @Bean
    public GetOrderAdminUseCase getOrderAdminUseCase(OrderRepository orderRepository) {
        return new GetOrderAdminUseCaseImpl(orderRepository);
    }

    @Bean
    public ShipOrderUseCase shipOrderUseCase(OrderRepository orderRepository,
                                             OrderEventPublisher orderEventPublisher, Clock clock,
                                             PlatformTransactionManager tx) {
        return transactional(new ShipOrderUseCaseImpl(orderRepository, orderEventPublisher, clock),
                ShipOrderUseCase.class, tx);
    }

    @Bean
    public DeliverOrderUseCase deliverOrderUseCase(OrderRepository orderRepository,
                                                   OrderEventPublisher orderEventPublisher, Clock clock,
                                                   PlatformTransactionManager tx) {
        return transactional(new DeliverOrderUseCaseImpl(orderRepository, orderEventPublisher, clock),
                DeliverOrderUseCase.class, tx);
    }

    @Bean
    public GetStockLevelsUseCase getStockLevelsUseCase(StockItemRepository stockItemRepository) {
        // Lectura pura sin lock: la consulta del CMS no compite con el checkout.
        return new GetStockLevelsUseCaseImpl(stockItemRepository);
    }

    @Bean
    public FindOrdersDueForExpirationUseCase findOrdersDueForExpirationUseCase(OrderRepository orderRepository,
                                                                               Clock clock) {
        return new FindOrdersDueForExpirationUseCaseImpl(orderRepository, clock);
    }

    @Bean
    public HandlePaymentOutcomeUseCase handlePaymentOutcomeUseCase(OrderRepository orderRepository,
                                                                   StockItemRepository stockItemRepository,
                                                                   StockMovementRepository stockMovementRepository,
                                                                   OrderEventPublisher orderEventPublisher,
                                                                   ResolveCouponRedemptionUseCase resolveCouponRedemption,
                                                                   Clock clock,
                                                                   PlatformTransactionManager tx) {
        return transactional(new HandlePaymentOutcomeUseCaseImpl(orderRepository, stockItemRepository,
                stockMovementRepository, orderEventPublisher, resolveCouponRedemption, clock),
                HandlePaymentOutcomeUseCase.class, tx);
    }

    @Bean
    public ExpireOrderUseCase expireOrderUseCase(OrderRepository orderRepository,
                                                 StockItemRepository stockItemRepository,
                                                 OrderEventPublisher orderEventPublisher,
                                                 AbandonInFlightPaymentUseCase abandonInFlightPayment,
                                                 ResolveCouponRedemptionUseCase resolveCouponRedemption,
                                                 Clock clock,
                                                 PlatformTransactionManager tx) {
        return transactional(new ExpireOrderUseCaseImpl(orderRepository, stockItemRepository,
                orderEventPublisher, abandonInFlightPayment, resolveCouponRedemption, clock),
                ExpireOrderUseCase.class, tx);
    }

    // -------------------------------------------------------- pago (módulo payment)

    /**
     * SIN proxy transaccional a propósito: entre los dos save hay una llamada HTTP al banco, y
     * envolver todo el caso de uso mantendría la transacción —y su conexión del pool— abierta
     * durante esa espera de red. Cada save es atómico por su cuenta (JdbcPaymentIntentRepository
     * es @Transactional), que es lo que este caso de uso necesita: no coordina dos agregados.
     * Además el intento en CREATED queda CONFIRMADO antes de hablar con el banco, así que un
     * fallo a mitad deja registro del cobro en vuelo en vez de borrarlo con el rollback.
     */
    @Bean
    public StartPaymentUseCase startPaymentUseCase(OrderRepository orderRepository,
                                                   PaymentIntentRepository paymentIntentRepository,
                                                   BankPaymentGateway bankPaymentGateway,
                                                   Clock clock) {
        return new StartPaymentUseCaseImpl(orderRepository, paymentIntentRepository,
                bankPaymentGateway, clock);
    }

    @Bean
    public HandleBankCallbackUseCase handleBankCallbackUseCase(PaymentIntentRepository paymentIntentRepository,
                                                               HandlePaymentOutcomeUseCase handlePaymentOutcome,
                                                               BankPaymentGateway bankPaymentGateway,
                                                               Clock clock,
                                                               PlatformTransactionManager tx) {
        return transactional(new HandleBankCallbackUseCaseImpl(paymentIntentRepository, handlePaymentOutcome,
                bankPaymentGateway, clock), HandleBankCallbackUseCase.class, tx);
    }

    @Bean
    public AbandonInFlightPaymentUseCase abandonInFlightPaymentUseCase(PaymentIntentRepository paymentIntentRepository,
                                                                       Clock clock) {
        // Sin proxy propio: se invoca DENTRO de la tx de ExpireOrderUseCase (misma tx física).
        return new AbandonInFlightPaymentUseCaseImpl(paymentIntentRepository, clock);
    }

    // -------------------------------------------------- cupones (módulo promotion, I-25)

    @Bean
    public ValidateCouponUseCase validateCouponUseCase(CouponRepository couponRepository,
                                                       CouponRedemptionRepository couponRedemptionRepository,
                                                       Clock clock) {
        // Consulta sin efectos (D-F4-3): lectura simple, sin proxy transaccional propio.
        return new ValidateCouponUseCaseImpl(couponRepository, couponRedemptionRepository, clock);
    }

    @Bean
    public RedeemCouponUseCase redeemCouponUseCase(CouponRepository couponRepository,
                                                   CouponRedemptionRepository couponRedemptionRepository,
                                                   Clock clock) {
        // Sin proxy propio: se invoca DENTRO de la tx del checkout (I-19, como AbandonInFlightPayment).
        return new RedeemCouponUseCaseImpl(couponRepository, couponRedemptionRepository, clock);
    }

    @Bean
    public ResolveCouponRedemptionUseCase resolveCouponRedemptionUseCase(
            CouponRedemptionRepository couponRedemptionRepository, Clock clock) {
        // Sin proxy propio: se invoca DENTRO de la tx de HandlePaymentOutcome/ExpireOrder (I-22).
        return new ResolveCouponRedemptionUseCaseImpl(couponRedemptionRepository, clock);
    }

    @Bean
    public CreateCouponUseCase createCouponUseCase(CouponRepository couponRepository, Clock clock,
                                                   PlatformTransactionManager tx) {
        return transactional(new CreateCouponUseCaseImpl(couponRepository, clock),
                CreateCouponUseCase.class, tx);
    }

    @Bean
    public DeactivateCouponUseCase deactivateCouponUseCase(CouponRepository couponRepository,
                                                           CouponRedemptionRepository couponRedemptionRepository,
                                                           PlatformTransactionManager tx) {
        return transactional(new DeactivateCouponUseCaseImpl(couponRepository, couponRedemptionRepository),
                DeactivateCouponUseCase.class, tx);
    }

    @Bean
    public ListCouponsUseCase listCouponsUseCase(CouponRepository couponRepository,
                                                 CouponRedemptionRepository couponRedemptionRepository) {
        return new ListCouponsUseCaseImpl(couponRepository, couponRedemptionRepository);
    }

    // ------------------------------------------------------------- stock + réplica

    @Bean
    public ReceiveStockUseCase receiveStockUseCase(StockItemRepository stockItemRepository,
                                                   StockMovementRepository stockMovementRepository,
                                                   Clock clock,
                                                   PlatformTransactionManager tx) {
        return transactional(new ReceiveStockUseCaseImpl(stockItemRepository, stockMovementRepository, clock),
                ReceiveStockUseCase.class, tx);
    }

    @Bean
    public ApplyProductEventUseCase applyProductEventUseCase(ProductReplicaRepository productReplicaRepository,
                                                             StockItemRepository stockItemRepository,
                                                             StockMovementRepository stockMovementRepository,
                                                             ProcessedEventRepository processedEventRepository,
                                                             PlatformTransactionManager tx) {
        return transactional(new ApplyProductEventUseCaseImpl(productReplicaRepository, stockItemRepository,
                stockMovementRepository, processedEventRepository), ApplyProductEventUseCase.class, tx);
    }

    // ------------------------------------------------------------------ privados

    /**
     * Envuelve el caso de uso en un proxy con {@link TransactionInterceptor}
     * (PROPAGATION_REQUIRED): equivale a @Transactional en cada método del port, sin
     * acoplar application a Spring. La tx cubre el save del agregado + la escritura de la
     * outbox (mismo commit: garantía del patrón Outbox, I-10).
     */
    private static <T> T transactional(T target, Class<T> port, PlatformTransactionManager transactionManager) {
        var attributeSource = new MatchAlwaysTransactionAttributeSource();
        attributeSource.setTransactionAttribute(
                new DefaultTransactionAttribute(TransactionDefinition.PROPAGATION_REQUIRED));
        var proxyFactory = new ProxyFactory(target);
        proxyFactory.setInterfaces(port);
        proxyFactory.addAdvice(new TransactionInterceptor(transactionManager, attributeSource));
        return port.cast(proxyFactory.getProxy());
    }
}
