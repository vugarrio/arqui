package es.ugarrio.arqui.order.infrastructure.rest.controller;

import es.ugarrio.arqui.order.application.port.in.order.DeliverOrderUseCase;
import es.ugarrio.arqui.order.application.port.in.order.GetOrderAdminUseCase;
import es.ugarrio.arqui.order.application.port.in.order.ListOrdersAdminUseCase;
import es.ugarrio.arqui.order.application.port.in.order.ShipOrderUseCase;
import es.ugarrio.arqui.order.domain.order.Order;
import es.ugarrio.arqui.order.domain.shared.OrderId;
import es.ugarrio.arqui.order.infrastructure.rest.payment.PaymentAttemptsReader;
import es.ugarrio.arqui.order.infrastructure.rest.api.AdminOrdersApi;
import es.ugarrio.arqui.order.infrastructure.rest.mapper.OrderRestMapper;
import es.ugarrio.arqui.order.infrastructure.rest.model.OrderPageResponse;
import es.ugarrio.arqui.order.infrastructure.rest.model.OrderResponse;
import es.ugarrio.arqui.order.infrastructure.rest.model.OrderStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * Backoffice de pedidos (ROLE_ADMIN, fase 4): listado cross-usuario, detalle y las dos
 * transiciones de gestor (ship/deliver). La cadena de seguridad de /api/admin/** ya exigió
 * el rol; aquí no se re-comprueba el dueño (a diferencia de OrdersController). Implementa
 * la interfaz generada; los ports in se invocan directos (sin mediator/bus).
 */
@RestController
public class AdminOrdersController implements AdminOrdersApi {

    private final ListOrdersAdminUseCase listOrdersAdminUseCase;
    private final GetOrderAdminUseCase getOrderAdminUseCase;
    private final ShipOrderUseCase shipOrderUseCase;
    private final DeliverOrderUseCase deliverOrderUseCase;
    private final PaymentAttemptsReader paymentAttemptsReader;

    public AdminOrdersController(ListOrdersAdminUseCase listOrdersAdminUseCase,
                                 GetOrderAdminUseCase getOrderAdminUseCase,
                                 ShipOrderUseCase shipOrderUseCase,
                                 DeliverOrderUseCase deliverOrderUseCase,
                                 PaymentAttemptsReader paymentAttemptsReader) {
        this.listOrdersAdminUseCase = listOrdersAdminUseCase;
        this.getOrderAdminUseCase = getOrderAdminUseCase;
        this.shipOrderUseCase = shipOrderUseCase;
        this.deliverOrderUseCase = deliverOrderUseCase;
        this.paymentAttemptsReader = paymentAttemptsReader;
    }

    @Override
    public ResponseEntity<OrderPageResponse> listOrdersAdmin(OrderStatus status, Integer page, Integer size) {
        int p = page == null ? 0 : page;
        int s = size == null ? 20 : size;
        var result = listOrdersAdminUseCase.execute(status == null ? null : status.getValue(), p, s);

        var response = new OrderPageResponse();
        response.setContent(result.content().stream().map(OrderRestMapper::toOrderSummary).toList());
        response.setPage(result.page());
        response.setSize(result.size());
        response.setTotalElements(result.totalElements());
        response.setTotalPages(s == 0 ? 0 : (int) Math.ceil((double) result.totalElements() / s));
        return ResponseEntity.ok(response);
    }

    @Override
    public ResponseEntity<OrderResponse> getOrderAdmin(UUID id) {
        return ResponseEntity.ok(orderResponse(getOrderAdminUseCase.execute(OrderId.of(id))));
    }

    @Override
    public ResponseEntity<OrderResponse> shipOrder(UUID id) {
        return ResponseEntity.ok(orderResponse(shipOrderUseCase.execute(OrderId.of(id))));
    }

    @Override
    public ResponseEntity<OrderResponse> deliverOrder(UUID id) {
        return ResponseEntity.ok(orderResponse(deliverOrderUseCase.execute(OrderId.of(id))));
    }

    private OrderResponse orderResponse(Order order) {
        return OrderRestMapper.toOrderResponse(order,
                paymentAttemptsReader.attemptsUsed(order.id().value()),
                paymentAttemptsReader.maxAttempts());
    }
}
