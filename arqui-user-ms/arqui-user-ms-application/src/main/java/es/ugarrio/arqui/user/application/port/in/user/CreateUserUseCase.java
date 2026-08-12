package es.ugarrio.arqui.user.application.port.in.user;

import es.ugarrio.arqui.user.application.user.command.CreateUserCommand;
import es.ugarrio.arqui.user.domain.model.User;

public interface CreateUserUseCase {
    User execute(CreateUserCommand command);
}
