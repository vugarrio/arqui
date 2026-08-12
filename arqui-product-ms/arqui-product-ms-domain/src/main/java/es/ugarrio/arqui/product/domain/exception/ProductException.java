package es.ugarrio.arqui.product.domain.exception;

/**
 * Jerarquía SELLADA de excepciones de dominio: el adapter REST puede mapearlas a HTTP
 * con un switch exhaustivo sin default — añadir una excepción nueva rompe la compilación
 * del mapeo, que es exactamente lo que queremos.
 */
public abstract sealed class ProductException extends RuntimeException
        permits DuplicateSkuException,
                InvalidProductDataException,
                InvalidProductStateException,
                ProductNotFoundException,
                ProductNotPublishableException {

    protected ProductException(String message) {
        super(message);
    }
}
