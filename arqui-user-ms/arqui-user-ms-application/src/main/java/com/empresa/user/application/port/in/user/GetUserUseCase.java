package com.empresa.user.application.port.in.user;

import com.empresa.user.domain.model.User;
import com.empresa.user.domain.model.UserId;

public interface GetUserUseCase {
    User execute(UserId id);
}
