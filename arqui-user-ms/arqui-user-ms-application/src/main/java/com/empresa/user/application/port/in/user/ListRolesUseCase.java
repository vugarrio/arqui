package com.empresa.user.application.port.in.user;

import com.empresa.user.domain.model.Role;

import java.util.List;

public interface ListRolesUseCase {
    List<Role> execute();
}
