package com.empresa.user.application.port.in.user;

import com.empresa.user.domain.model.UserId;
import com.empresa.user.domain.model.UserStatus;

public interface ChangeUserStatusUseCase {
    void execute(UserId id, UserStatus newStatus);
}
