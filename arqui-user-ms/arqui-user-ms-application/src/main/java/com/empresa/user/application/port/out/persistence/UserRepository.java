package com.empresa.user.application.port.out.persistence;

import com.empresa.user.application.common.PageResult;
import com.empresa.user.application.user.command.UserSearchCriteria;
import com.empresa.user.domain.model.User;
import com.empresa.user.domain.model.UserId;

import java.util.Optional;

public interface UserRepository {
    User save(User user);
    Optional<User> findById(UserId id);
    Optional<User> findByEmail(String email);
    void deleteById(UserId id);
    PageResult<User> findAll(UserSearchCriteria criteria);
}
