package es.ugarrio.arqui.user.domain.exception;

public class InvalidRefreshTokenException extends DomainException {
    public InvalidRefreshTokenException(String message) {
        super(message);
    }
}
