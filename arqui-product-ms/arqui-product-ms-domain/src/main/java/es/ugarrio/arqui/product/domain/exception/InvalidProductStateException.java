package es.ugarrio.arqui.product.domain.exception;

/** Transición de ciclo de vida no permitida (I-3: BORRADOR→PUBLICADO→DESCATALOGADO, terminal). */
public final class InvalidProductStateException extends ProductException {

    public InvalidProductStateException(String message) {
        super(message);
    }
}
