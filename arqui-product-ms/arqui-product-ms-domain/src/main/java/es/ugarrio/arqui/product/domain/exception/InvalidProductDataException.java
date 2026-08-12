package es.ugarrio.arqui.product.domain.exception;

/** Dato de entrada que viola un invariante estructural (I-1, I-2 formato, I-5 físico/digital…). */
public final class InvalidProductDataException extends ProductException {

    public InvalidProductDataException(String message) {
        super(message);
    }
}
