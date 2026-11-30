package es.ugarrio.arqui.user.infrastructure.persistence.mapper;

import es.ugarrio.arqui.user.domain.model.*;
import es.ugarrio.arqui.user.infrastructure.persistence.entity.RoleJpaEntity;
import es.ugarrio.arqui.user.infrastructure.persistence.entity.UserJpaEntity;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.Named;
import java.util.*;
import java.util.stream.Collectors;

@Mapper(componentModel = "spring")
public interface UserPersistenceMapper {

    @Mapping(target = "id", source = "id", qualifiedByName = "unwrapUserId")
    @Mapping(target = "email", source = "email", qualifiedByName = "unwrapEmail")
    @Mapping(target = "addressStreet", source = "address", qualifiedByName = "addressToStreet")
    @Mapping(target = "addressCity", source = "address", qualifiedByName = "addressToCity")
    @Mapping(target = "addressZipCode", source = "address", qualifiedByName = "addressToZipCode")
    @Mapping(target = "addressCountry", source = "address", qualifiedByName = "addressToCountry")
    @Mapping(target = "passwordHash", source = "passwordHash")
    @Mapping(target = "roles", source = "roles", qualifiedByName = "rolesToEntities")
    @Mapping(target = "status", source = "status")
    // La versión viaja con el agregado en los dos sentidos: es lo que permite que el UPDATE
    // compare contra la fila leída y detecte el conflicto (nunca se relee de BD antes de guardar).
    @Mapping(target = "version", source = "version")
    UserJpaEntity toEntity(User user);

    @Mapping(target = "id", source = "id", qualifiedByName = "wrapUserId")
    @Mapping(target = "email", source = "email", qualifiedByName = "wrapEmail")
    @Mapping(target = "address", source = ".", qualifiedByName = "entityToAddress")
    @Mapping(target = "passwordHash", source = "passwordHash")
    @Mapping(target = "roles", source = "roles", qualifiedByName = "entitiesToRoles")
    @Mapping(target = "status", source = "status")
    @Mapping(target = "version", source = "version")
    User toDomain(UserJpaEntity entity);

    @Named("rolesToEntities")
    default Set<RoleJpaEntity> rolesToEntities(Set<Role> roles) {
        if (roles == null) return new HashSet<>();
        return roles.stream().map(this::roleToEntity).collect(Collectors.toSet());
    }

    @Named("entitiesToRoles")
    default Set<Role> entitiesToRoles(Set<RoleJpaEntity> entities) {
        if (entities == null) return new HashSet<>();
        return entities.stream().map(this::entityToRole).collect(Collectors.toSet());
    }

    default RoleJpaEntity roleToEntity(Role role) { return new RoleJpaEntity(role.id().value(), role.name()); }
    default Role entityToRole(RoleJpaEntity entity) { return new Role(new RoleId(entity.getId()), entity.getName()); }

    @Named("unwrapUserId") default UUID unwrapUserId(UserId id) { return id != null ? id.value() : null; }
    @Named("wrapUserId") default UserId wrapUserId(UUID id) { return id != null ? new UserId(id) : null; }
    @Named("unwrapEmail") default String unwrapEmail(Email email) { return email != null ? email.value() : null; }
    @Named("wrapEmail") default Email wrapEmail(String email) { return email != null ? new Email(email) : null; }
    @Named("addressToStreet") default String addressToStreet(Address a) { return a != null ? a.street() : null; }
    @Named("addressToCity") default String addressToCity(Address a) { return a != null ? a.city() : null; }
    @Named("addressToZipCode") default String addressToZipCode(Address a) { return a != null ? a.zipCode() : null; }
    @Named("addressToCountry") default String addressToCountry(Address a) { return a != null ? a.country() : null; }

    @Named("entityToAddress")
    default Address entityToAddress(UserJpaEntity e) {
        if (e == null || e.getAddressStreet() == null) return null;
        return new Address(e.getAddressStreet(), e.getAddressCity(), e.getAddressZipCode(), e.getAddressCountry());
    }
}
