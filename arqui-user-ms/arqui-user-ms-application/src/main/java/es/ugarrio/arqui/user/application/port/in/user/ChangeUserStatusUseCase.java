package es.ugarrio.arqui.user.application.port.in.user;

import es.ugarrio.arqui.user.domain.model.UserId;
import es.ugarrio.arqui.user.domain.model.UserStatus;

public interface ChangeUserStatusUseCase {
    void execute(UserId id, UserStatus newStatus);
}
