package es.ugarrio.arqui.user.infrastructure.rest.controller;

import es.ugarrio.arqui.user.application.port.in.user.*;
import es.ugarrio.arqui.user.application.user.command.*;
import es.ugarrio.arqui.user.domain.model.UserId;
import es.ugarrio.arqui.user.infrastructure.rest.api.UsersApi;
import es.ugarrio.arqui.user.infrastructure.rest.mapper.UserRestMapper;
import es.ugarrio.arqui.user.infrastructure.rest.model.*;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.RestController;
import java.util.UUID;

@RestController
@RequiredArgsConstructor
public class UserController implements UsersApi {
    private final CreateUserUseCase createUserUseCase;
    private final GetUserUseCase getUserUseCase;
    private final UpdateUserUseCase updateUserUseCase;
    private final DeleteUserUseCase deleteUserUseCase;
    private final AssignRolesUseCase assignRolesUseCase;
    private final ListUsersUseCase listUsersUseCase;
    private final ChangeUserStatusUseCase changeUserStatusUseCase;
    private final UserRestMapper mapper;

    @Override
    public ResponseEntity<UserResponse> createUser(CreateUserRequest req) {
        return ResponseEntity.status(HttpStatus.CREATED).body(mapper.toResponse(createUserUseCase.execute(mapper.toCreateCommand(req))));
    }

    @Override
    public ResponseEntity<UserResponse> getUserById(UUID id) {
        return ResponseEntity.ok(mapper.toResponse(getUserUseCase.execute(new UserId(id))));
    }

    @Override
    public ResponseEntity<UserResponse> updateUser(UUID id, UpdateUserRequest req) {
        return ResponseEntity.ok(mapper.toResponse(updateUserUseCase.execute(new UserId(id), mapper.toUpdateCommand(req))));
    }

    @Override
    public ResponseEntity<Void> deleteUser(UUID id) {
        deleteUserUseCase.execute(new UserId(id));
        return ResponseEntity.noContent().build();
    }

    @Override
    public ResponseEntity<UserResponse> assignRoles(UUID id, AssignRolesRequest req) {
        return ResponseEntity.ok(mapper.toResponse(assignRolesUseCase.execute(mapper.toAssignCommand(id, req))));
    }

    @Override
    public ResponseEntity<UserResponse> getCurrentUser() {
        String principal = SecurityContextHolder.getContext().getAuthentication().getName();
        return ResponseEntity.ok(mapper.toResponse(getUserUseCase.execute(new UserId(UUID.fromString(principal)))));
    }

    @Override
    public ResponseEntity<UserPageResponse> listUsers(Integer page, Integer size, String search, UserStatus status, String role, String sort, String direction) {
        UserSearchCriteria criteria = new UserSearchCriteria(search, mapper.toDomainStatus(status), role, page, size, sort, direction);
        return ResponseEntity.ok(mapper.toPageResponse(listUsersUseCase.execute(criteria)));
    }

    @Override
    public ResponseEntity<Void> changeUserStatus(UUID id, ChangeUserStatusRequest req) {
        changeUserStatusUseCase.execute(new UserId(id), mapper.toDomainStatus(req.getStatus()));
        return ResponseEntity.noContent().build();
    }
}
