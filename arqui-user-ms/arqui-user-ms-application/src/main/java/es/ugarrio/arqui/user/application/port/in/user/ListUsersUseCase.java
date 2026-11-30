package es.ugarrio.arqui.user.application.port.in.user;

import es.ugarrio.arqui.user.application.common.PageResult;
import es.ugarrio.arqui.user.application.user.command.UserSearchCriteria;
import es.ugarrio.arqui.user.domain.model.User;

public interface ListUsersUseCase {
    PageResult<User> execute(UserSearchCriteria criteria);
}
