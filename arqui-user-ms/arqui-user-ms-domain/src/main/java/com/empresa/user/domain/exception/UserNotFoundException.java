package com.empresa.user.domain.exception;

import com.empresa.user.domain.model.UserId;

public class UserNotFoundException extends DomainException {
    public UserNotFoundException(UserId id) {
        super("User with id " + id.value() + " not found");
    }
}
