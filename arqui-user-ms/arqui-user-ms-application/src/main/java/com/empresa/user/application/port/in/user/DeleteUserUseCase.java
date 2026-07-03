package com.empresa.user.application.port.in.user;

import com.empresa.user.domain.model.UserId;

public interface DeleteUserUseCase {
    void execute(UserId id);
}
