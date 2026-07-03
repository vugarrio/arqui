package com.empresa.user.application.port.in.user;

import com.empresa.user.application.common.PageResult;
import com.empresa.user.application.user.command.UserSearchCriteria;
import com.empresa.user.domain.model.User;

public interface ListUsersUseCase {
    PageResult<User> execute(UserSearchCriteria criteria);
}
