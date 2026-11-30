package es.ugarrio.arqui.user.application.port.in.auth;

import es.ugarrio.arqui.user.application.auth.command.AuthenticateCommand;

public interface AuthenticateUserUseCase {
    /** Returns a signed JWT token string. */
    String execute(AuthenticateCommand command);
}
