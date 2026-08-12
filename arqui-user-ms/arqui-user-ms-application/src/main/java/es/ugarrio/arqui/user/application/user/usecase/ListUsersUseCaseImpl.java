package es.ugarrio.arqui.user.application.user.usecase;

import es.ugarrio.arqui.user.application.common.PageResult;
import es.ugarrio.arqui.user.application.port.in.user.ListUsersUseCase;
import es.ugarrio.arqui.user.application.port.out.persistence.UserRepository;
import es.ugarrio.arqui.user.application.user.command.UserSearchCriteria;
import es.ugarrio.arqui.user.domain.model.User;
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
