package es.ugarrio.arqui.order.domain.stock;

/** Tipos del libro de movimientos (I-11). En BD: ENTRADA | VENTA | AJUSTE. */
public enum StockMovementType {
    /** Recepción de mercancía (UC-10): suma con referencia de albarán o motivo. */
    RECEIPT,
    /** Confirmación de reserva al pagarse el pedido: on_hand baja. */
    SALE,
    /** Ajuste absoluto tras inventario (aplazado a fase 3; el tipo queda modelado). */
    ADJUSTMENT
}
