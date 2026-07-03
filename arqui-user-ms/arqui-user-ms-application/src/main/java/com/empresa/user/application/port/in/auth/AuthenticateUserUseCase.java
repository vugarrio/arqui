package com.empresa.user.application.port.in.auth;

import com.empresa.user.application.auth.command.AuthenticateCommand;

public interface AuthenticateUserUseCase {
    /** Returns a signed JWT token string. */
    String execute(AuthenticateCommand command);
}
