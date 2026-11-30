package es.ugarrio.arqui.order.domain.exception;

/**
 * Base sealed de las excepciones de negocio del contexto Pedidos: el mapeo a HTTP en el
 * RestExceptionHandler será un switch exhaustivo sin default — añadir una excepción nueva
 * rompe la compilación del handler, que es exactamente el aviso que queremos.
 */
public abstract sealed class OrderException extends RuntimeException
        permits InvalidOrderDataException, InvalidOrderStateException, OrderNotFoundException,
        ProductNotPurchasableException, InsufficientStockException, StockItemNotFoundException,
        InvalidStockOperationException, PaymentIntentNotFoundException, InvalidPaymentStateException,
        PaymentAlreadyInFlightException, InvalidCouponDataException, CouponNotFoundException,
        CouponRejectedException, CouponCodeTakenException {

    protected OrderException(String message) {
        super(message);
    }
}
