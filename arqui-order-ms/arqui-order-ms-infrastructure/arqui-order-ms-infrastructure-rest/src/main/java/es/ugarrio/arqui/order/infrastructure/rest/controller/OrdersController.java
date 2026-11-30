package es.ugarrio.arqui.order.infrastructure.rest.controller;

import es.ugarrio.arqui.order.application.checkout.command.CheckoutCommand;
import es.ugarrio.arqui.order.application.port.in.checkout.CheckoutUseCase;
import es.ugarrio.arqui.order.application.port.in.order.GetOrderUseCase;
import es.ugarrio.arqui.order.application.port.in.order.ListMyOrdersUseCase;
import es.ugarrio.arqui.order.application.port.out.persistence.OrderRepository;
import es.ugarrio.arqui.order.domain.order.Order;
import es.ugarrio.arqui.order.domain.shared.OrderId;
import es.ugarrio.arqui.order.infrastructure.rest.payment.PaymentAttemptsReader;
import es.ugarrio.arqui.order.infrastructure.rest.payment.StartPaymentHandler;
import es.ugarrio.arqui.platform.security.CurrentUser;
import es.ugarrio.arqui.order.infrastructure.rest.api.OrdersApi;
import es.ugarrio.arqui.order.infrastructure.rest.mapper.OrderRestMapper;
import es.ugarrio.arqui.order.infrastructure.rest.model.CheckoutRequest;
import es.ugarrio.arqui.order.infrastructure.rest.model.OrderPageResponse;
import es.ugarrio.arqui.order.infrastructure.rest.model.OrderResponse;
import es.ugarrio.arqui.order.infrastructure.rest.model.PaymentStartedResponse;
import es.ugarrio.arqui.order.infrastructure.rest.model.ShippingAddress;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.util.List;
import java.util.UUID;

/**
 * Superficie pedidos + arranque de pago (ROLE_USER). El userId sale del JWT (`sub`);
 * el detalle de un pedido ajeno responde 404 (lo decide GetOrderUseCase). Implementa la
 * interfaz generada; los ports in se invocan directos (sin mediator/bus).
 */
@RestController
public class OrdersController implements OrdersApi {

    private final CheckoutUseCase checkoutUseCase;
    private final GetOrderUseCase getOrderUseCase;
    private final ListMyOrdersUseCase listMyOrdersUseCase;
    private final StartPaymentHandler startPaymentHandler;
    private final OrderRepository orderRepository;
    private final PaymentAttemptsReader paymentAttemptsReader;

    public OrdersController(CheckoutUseCase checkoutUseCase,
                            GetOrderUseCase getOrderUseCase,
                            ListMyOrdersUseCase listMyOrdersUseCase,
                            StartPaymentHandler startPaymentHandler,
                            OrderRepository orderRepository,
                            PaymentAttemptsReader paymentAttemptsReader) {
        this.checkoutUseCase = checkoutUseCase;
        this.getOrderUseCase = getOrderUseCase;
        this.listMyOrdersUseCase = listMyOrdersUseCase;
        this.startPaymentHandler = startPaymentHandler;
        this.orderRepository = orderRepository;
        this.paymentAttemptsReader = paymentAttemptsReader;
    }

    @Override
    public ResponseEntity<OrderResponse> checkout(UUID idempotencyKey, CheckoutRequest request) {
        UUID userId = CurrentUser.fromContext().userId();
        // I-14: si ya había pedido con esta clave, el checkout lo devolverá igual → 200 (reenvío).
        boolean existedBefore = orderRepository
                .findByUserIdAndIdempotencyKey(userId, idempotencyKey.toString()).isPresent();
        var order = checkoutUseCase.execute(new CheckoutCommand(
                userId, idempotencyKey.toString(), toAddressData(request.getShippingAddress())));
        var body = orderResponse(order);
        if (existedBefore) {
            return ResponseEntity.ok(body);
        }
        return ResponseEntity.created(URI.create("/api/orders/" + order.id().value())).body(body);
    }

    @Override
    public ResponseEntity<OrderResponse> getOrder(UUID id) {
        var order = getOrderUseCase.execute(OrderId.of(id), CurrentUser.fromContext().userId());
        return ResponseEntity.ok(orderResponse(order));
    }

    @Override
    public ResponseEntity<OrderPageResponse> listMyOrders(Integer page, Integer size) {
        List<Order> orders = listMyOrdersUseCase.execute(CurrentUser.fromContext().userId());
        int p = page == null ? 0 : page;
        int s = size == null ? 20 : size;
        int from = Math.min(p * s, orders.size());
        int to = Math.min(from + s, orders.size());
        var pageContent = orders.subList(from, to).stream()
                .map(OrderRestMapper::toOrderSummary)
                .toList();

        var response = new OrderPageResponse();
        response.setContent(pageContent);
        response.setPage(p);
        response.setSize(s);
        response.setTotalElements((long) orders.size());
        response.setTotalPages(s == 0 ? 0 : (int) Math.ceil((double) orders.size() / s));
        return ResponseEntity.ok(response);
    }

    @Override
    public ResponseEntity<PaymentStartedResponse> startPayment(UUID id) {
        UUID userId = CurrentUser.fromContext().userId();
        // Delegado al handler del paquete rest.payment: el controller no toca el modelo de pago (I-18).
        return ResponseEntity.accepted().body(startPaymentHandler.start(id, userId));
    }

    // ------------------------------------------------------------------ privados

    private OrderResponse orderResponse(Order order) {
        return OrderRestMapper.toOrderResponse(order,
                paymentAttemptsReader.attemptsUsed(order.id().value()),
                paymentAttemptsReader.maxAttempts());
    }

    private static CheckoutCommand.ShippingAddressData toAddressData(ShippingAddress address) {
        if (address == null) {
            return null;
        }
        return new CheckoutCommand.ShippingAddressData(
                address.getRecipient(), address.getStreet(), address.getLine2(), address.getPostalCode(),
                address.getCity(), address.getProvince(), address.getCountryCode(), address.getPhone());
    }
}
