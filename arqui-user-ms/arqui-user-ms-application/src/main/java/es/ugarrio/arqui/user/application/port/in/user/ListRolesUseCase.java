package es.ugarrio.arqui.user.application.port.in.user;

import es.ugarrio.arqui.user.domain.model.Role;

import java.util.List;

public interface ListRolesUseCase {
    List<Role> execute();
}
