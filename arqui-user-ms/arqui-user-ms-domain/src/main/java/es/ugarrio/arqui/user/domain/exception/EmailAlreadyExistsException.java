package es.ugarrio.arqui.user.domain.exception;

public class EmailAlreadyExistsException extends DomainException {
    public EmailAlreadyExistsException(String email) {
        super("Email already in use: " + email);
    }
}
