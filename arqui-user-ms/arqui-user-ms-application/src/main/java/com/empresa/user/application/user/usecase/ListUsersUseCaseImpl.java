package com.empresa.user.application.user.usecase;

import com.empresa.user.application.common.PageResult;
import com.empresa.user.application.port.in.user.ListUsersUseCase;
import com.empresa.user.application.port.out.persistence.UserRepository;
import com.empresa.user.application.user.command.UserSearchCriteria;
import com.empresa.user.domain.model.User;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

// NO usar @Service ni @Transactional aquí. Esta es la capa de Aplicación pura.
// Spring configurará el Bean en BeanConfiguration.
@Slf4j
@RequiredArgsConstructor
public class ListUsersUseCaseImpl implements ListUsersUseCase {

    private final UserRepository userRepository;

    @Override
    public PageResult<User> execute(UserSearchCriteria criteria) {
        log.debug("[ListUsers] IN  page={} size={} search={} status={} role={}",
                criteria.page(), criteria.size(), criteria.search(), criteria.status(), criteria.roleName());
        var result = userRepository.findAll(criteria);
        log.debug("[ListUsers] OUT totalElements={} totalPages={} page={}",
                result.totalElements(), result.totalPages(), result.page());
        return result;
    }
}
