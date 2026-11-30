package es.ugarrio.arqui.user.domain.exception;

import es.ugarrio.arqui.user.domain.model.UserId;

public class UserNotFoundException extends DomainException {
    public UserNotFoundException(UserId id) {
        super("User with id " + id.value() + " not found");
    }
}
