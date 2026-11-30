package es.ugarrio.arqui.user.application.user.command;

import es.ugarrio.arqui.user.domain.model.Address;

public record UpdateUserCommand(
        String firstName,
        String lastName,
        Address address
) {
}
