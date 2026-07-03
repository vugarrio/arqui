package com.empresa.notification.domain.exception;

public class InvalidNotificationStateException extends DomainException {

    public InvalidNotificationStateException(String message) {
        super(message);
    }
}
