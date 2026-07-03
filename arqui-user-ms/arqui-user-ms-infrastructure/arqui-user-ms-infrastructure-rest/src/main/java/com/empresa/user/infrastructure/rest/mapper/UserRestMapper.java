package com.empresa.user.infrastructure.rest.mapper;

import com.empresa.user.application.common.PageResult;
import com.empresa.user.application.user.command.*;
import com.empresa.user.domain.model.*;
import com.empresa.user.infrastructure.rest.model.AddressDto;
import com.empresa.user.infrastructure.rest.model.AssignRolesRequest;
import com.empresa.user.infrastructure.rest.model.CreateUserRequest;
import com.empresa.user.infrastructure.rest.model.RoleResponse;
import com.empresa.user.infrastructure.rest.model.UpdateUserRequest;
import com.empresa.user.infrastructure.rest.model.UserPageResponse;
import com.empresa.user.infrastructure.rest.model.UserResponse;
import com.empresa.user.infrastructure.rest.model.UserStatus;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.Named;
import java.util.*;

@Mapper(componentModel = "spring")
public interface UserRestMapper {

    @Mapping(target = "email", source = "email", qualifiedByName = "mapEmailToDomain")
    @Mapping(target = "rawPassword", source = "password")
    CreateUserCommand toCreateCommand(CreateUserRequest request);

    UpdateUserCommand toUpdateCommand(UpdateUserRequest request);

    default AssignRolesCommand toAssignCommand(UUID userId, AssignRolesRequest request) {
        return new AssignRolesCommand(
                userId != null ? userId.toString() : null,
                request != null && request.getRoles() != null ? Set.copyOf(request.getRoles()) : Set.of());
    }

    @Mapping(target = "id", source = "id", qualifiedByName = "mapUserIdToUUID")
    @Mapping(target = "email", source = "email", qualifiedByName = "mapEmailToString")
    @Mapping(target = "roles", source = "roles", qualifiedByName = "mapRolesToStrings")
    @Mapping(target = "status", source = "status", qualifiedByName = "mapDomainStatusToApi")
    UserResponse toResponse(User user);

    @Mapping(target = "id", source = "id", qualifiedByName = "mapRoleIdToUUID")
    RoleResponse toRoleResponse(Role role);

    default UserPageResponse toPageResponse(PageResult<User> pageResult) {
        var response = new UserPageResponse();
        response.setContent(pageResult.content().stream().map(this::toResponse).toList());
        response.setPage(pageResult.page());
        response.setSize(pageResult.size());
        response.setTotalElements(pageResult.totalElements());
        response.setTotalPages(pageResult.totalPages());
        return response;
    }

    /** Conversión API → dominio: usada manualmente en el controller. */
    default com.empresa.user.domain.model.UserStatus toDomainStatus(UserStatus apiStatus) {
        if (apiStatus == null) return null;
        return com.empresa.user.domain.model.UserStatus.valueOf(apiStatus.getValue());
    }

    Address map(AddressDto value);
    AddressDto map(Address value);

    @Named("mapUserIdToUUID")
    default UUID mapUserIdToUUID(UserId id) { return id != null ? id.value() : null; }

    @Named("mapRoleIdToUUID")
    default UUID mapRoleIdToUUID(RoleId id) { return id != null ? id.value() : null; }

    @Named("mapEmailToString")
    default String mapEmailToString(Email email) { return email != null ? email.value() : null; }

    @Named("mapEmailToDomain")
    default Email mapEmailToDomain(String email) { return email != null ? new Email(email) : null; }

    @Named("mapRolesToStrings")
    default List<String> mapRolesToStrings(Set<Role> roles) {
        if (roles == null) return List.of();
        return roles.stream().map(Role::name).toList();
    }

    @Named("mapDomainStatusToApi")
    default UserStatus mapDomainStatusToApi(com.empresa.user.domain.model.UserStatus status) {
        if (status == null) return null;
        return UserStatus.fromValue(status.name());
    }
}
