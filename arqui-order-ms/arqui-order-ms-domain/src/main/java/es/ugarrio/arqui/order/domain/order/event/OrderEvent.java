package es.ugarrio.arqui.order.domain.order.event;

/**
 * Eventos de negocio del pedido que SÍ salen al bus (análisis §5). Los hechos internos
 * (PedidoCreado, ReservaCreada, PagoAutorizado…) no se modelan como eventos: no tienen
 * consumidor y externalizarlos acoplaría a la mecánica interna del checkout.
 * La application los extrae con {@code pullDomainEvents()} y los entrega al port out
 * {@code OrderEventPublisher} en la MISMA transacción (I-10) — el adapter escribe outbox.
 */
public sealed interface OrderEvent permits OrderPaid, OrderExpired, OrderShipped, OrderDelivered {
}
