package com.empresa.user.application.user.command;

import com.empresa.user.domain.model.Address;

public record UpdateUserCommand(
        String firstName,
        String lastName,
        Address address
) {
}
