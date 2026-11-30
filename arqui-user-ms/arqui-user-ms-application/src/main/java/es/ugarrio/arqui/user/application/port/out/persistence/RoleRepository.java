package es.ugarrio.arqui.user.application.port.out.persistence;

import es.ugarrio.arqui.user.domain.model.Role;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface RoleRepository {
    Optional<Role> findByName(String name);
    List<Role> findAllByNameIn(Collection<String> names);
    Role save(Role role);
    List<Role> findAll();
}
