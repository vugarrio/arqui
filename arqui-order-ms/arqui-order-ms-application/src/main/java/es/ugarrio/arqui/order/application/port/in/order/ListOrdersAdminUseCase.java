package es.ugarrio.arqui.order.application.port.in.order;

import es.ugarrio.arqui.order.domain.order.Order;

import java.util.List;

/**
 * Backoffice (fase 4): listado cross-usuario con filtro opcional por estado, más
 * recientes primero. El token de estado llega restringido por el enum del contrato
 * REST; aquí es un String para no acoplar application a lo generado.
 */
public interface ListOrdersAdminUseCase {

    OrdersPage execute(String statusToken, int page, int size);

    /** Página propia: application no conoce el Pageable de Spring. */
    record OrdersPage(List<Order> content, int page, int size, long totalElements) {}
}
