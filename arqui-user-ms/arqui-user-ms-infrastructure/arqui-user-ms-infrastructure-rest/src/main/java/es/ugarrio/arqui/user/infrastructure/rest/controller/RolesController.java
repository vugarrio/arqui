package es.ugarrio.arqui.user.infrastructure.rest.controller;

import es.ugarrio.arqui.user.application.port.in.user.ListRolesUseCase;
import es.ugarrio.arqui.user.infrastructure.rest.api.RolesApi;
import es.ugarrio.arqui.user.infrastructure.rest.mapper.UserRestMapper;
import es.ugarrio.arqui.user.infrastructure.rest.model.RoleResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequiredArgsConstructor
public class RolesController implements RolesApi {

    private final ListRolesUseCase listRolesUseCase;
    private final UserRestMapper mapper;

    @Override
    public ResponseEntity<List<RoleResponse>> listRoles() {
        var roles = listRolesUseCase.execute()
                .stream()
                .map(mapper::toRoleResponse)
                .toList();
        return ResponseEntity.ok(roles);
    }
}
