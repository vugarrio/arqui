package es.ugarrio.arqui.user.application.port.in.user;

import es.ugarrio.arqui.user.application.user.command.UpdateUserCommand;
import es.ugarrio.arqui.user.domain.model.User;
import es.ugarrio.arqui.user.domain.model.UserId;

public interface UpdateUserUseCase {
    User execute(UserId id, UpdateUserCommand command);
}
