package es.ugarrio.arqui.user.application.port.out.persistence;

import es.ugarrio.arqui.user.application.common.PageResult;
import es.ugarrio.arqui.user.application.user.command.UserSearchCriteria;
import es.ugarrio.arqui.user.domain.model.User;
import es.ugarrio.arqui.user.domain.model.UserId;

import java.util.Optional;

public interface UserRepository {
    User save(User user);
    Optional<User> findById(UserId id);
    Optional<User> findByEmail(String email);
    void deleteById(UserId id);
    PageResult<User> findAll(UserSearchCriteria criteria);
}
