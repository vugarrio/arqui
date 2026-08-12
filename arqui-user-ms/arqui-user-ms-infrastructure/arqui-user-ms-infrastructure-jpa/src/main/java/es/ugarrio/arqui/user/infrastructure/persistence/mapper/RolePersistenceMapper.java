package es.ugarrio.arqui.user.infrastructure.persistence.mapper;

import es.ugarrio.arqui.user.domain.model.Role;
import es.ugarrio.arqui.user.domain.model.RoleId;
import es.ugarrio.arqui.user.infrastructure.persistence.entity.RoleJpaEntity;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.Named;
import java.util.UUID;

@Mapper(componentModel = "spring")
public interface RolePersistenceMapper {
    @Mapping(target = "id", source = "id", qualifiedByName = "unwrapRoleId")
    RoleJpaEntity toEntity(Role role);

    @Mapping(target = "id", source = "id", qualifiedByName = "wrapRoleId")
    Role toDomain(RoleJpaEntity entity);

    @Named("unwrapRoleId") default UUID unwrapRoleId(RoleId id) { return id != null ? id.value() : null; }
    @Named("wrapRoleId") default RoleId wrapRoleId(UUID id) { return id != null ? new RoleId(id) : null; }
}
