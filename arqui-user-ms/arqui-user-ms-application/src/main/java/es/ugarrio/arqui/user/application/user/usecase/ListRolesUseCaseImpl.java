package es.ugarrio.arqui.user.application.user.usecase;

import es.ugarrio.arqui.user.application.port.in.user.ListRolesUseCase;
import es.ugarrio.arqui.user.application.port.out.persistence.RoleRepository;
import es.ugarrio.arqui.user.domain.model.Role;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import java.util.List;

// NO usar @Service ni @Transactional aquí. Esta es la capa de Aplicación pura.
// Spring configurará el Bean en BeanConfiguration.
@Slf4j
@RequiredArgsConstructor
public class ListRolesUseCaseImpl implements ListRolesUseCase {

    private final RoleRepository roleRepository;

    @Override
    public List<Role> execute() {
        log.debug("[ListRoles] IN");
        var roles = roleRepository.findAll();
        log.debug("[ListRoles] OUT count={} roles={}", roles.size(), roles.stream().map(Role::name).toList());
        return roles;
    }
}
