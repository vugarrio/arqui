package com.empresa.user.application.port.in.user;

import com.empresa.user.application.user.command.CreateUserCommand;
import com.empresa.user.domain.model.User;

public interface CreateUserUseCase {
    User execute(CreateUserCommand command);
}
