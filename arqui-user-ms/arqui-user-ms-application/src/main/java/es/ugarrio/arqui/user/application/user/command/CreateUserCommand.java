package es.ugarrio.arqui.user.application.user.command;

import es.ugarrio.arqui.user.domain.model.Address;
import es.ugarrio.arqui.user.domain.model.Email;

public record CreateUserCommand(
        String firstName,
        String lastName,
        Email email,
        Address address,
        String rawPassword
) {
}
