package com.empresa.user.infrastructure.persistence.adapter;

import com.empresa.user.application.port.out.persistence.RoleRepository;
import com.empresa.user.domain.model.Role;
import com.empresa.user.infrastructure.persistence.mapper.RolePersistenceMapper;
import com.empresa.user.infrastructure.persistence.repository.JpaRoleRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Component
@RequiredArgsConstructor
public class RolePersistenceAdapter implements RoleRepository {
    private final JpaRoleRepository jpaRoleRepository;
    private final RolePersistenceMapper mapper;

    @Override
    public Optional<Role> findByName(String name) { return jpaRoleRepository.findByName(name).map(mapper::toDomain); }

    @Override
    public List<Role> findAllByNameIn(Collection<String> names) { return jpaRoleRepository.findByNameIn(names).stream().map(mapper::toDomain).toList(); }

    @Override
    public Role save(Role role) { return mapper.toDomain(jpaRoleRepository.save(mapper.toEntity(role))); }

    @Override
    public List<Role> findAll() { return jpaRoleRepository.findAll().stream().map(mapper::toDomain).toList(); }
}
