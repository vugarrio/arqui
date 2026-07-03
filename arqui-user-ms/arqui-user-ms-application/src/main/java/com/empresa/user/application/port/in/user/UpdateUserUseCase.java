package com.empresa.user.application.port.in.user;

import com.empresa.user.application.user.command.UpdateUserCommand;
import com.empresa.user.domain.model.User;
import com.empresa.user.domain.model.UserId;

public interface UpdateUserUseCase {
    User execute(UserId id, UpdateUserCommand command);
}
