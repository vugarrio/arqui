package com.empresa.user.application.user.command;

import com.empresa.user.domain.model.Address;
import com.empresa.user.domain.model.Email;

public record CreateUserCommand(
        String firstName,
        String lastName,
        Email email,
        Address address,
        String rawPassword
) {
}
