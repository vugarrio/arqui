package es.ugarrio.arqui.user.application.port.in.user;

import es.ugarrio.arqui.user.domain.model.UserId;

public interface DeleteUserUseCase {
    void execute(UserId id);
}
