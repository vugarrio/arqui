package com.empresa.user.infrastructure.rest.controller;

import com.empresa.user.application.port.in.user.ListRolesUseCase;
import com.empresa.user.infrastructure.rest.api.RolesApi;
import com.empresa.user.infrastructure.rest.mapper.UserRestMapper;
import com.empresa.user.infrastructure.rest.model.RoleResponse;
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
