package es.ugarrio.arqui.notification.domain.exception;

/**
 * Excepcion base del dominio. No extiende de ninguna libreria externa.
 */
public class DomainException extends RuntimeException {

    public DomainException(String message) {
        super(message);
    }

    public DomainException(String message, Throwable cause) {
        super(message, cause);
    }
}
