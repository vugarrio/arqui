package com.empresa.user.application.port.in.user;

import com.empresa.user.application.user.command.AssignRolesCommand;
import com.empresa.user.domain.model.User;

/**
 * Puerto de entrada: asigna (reemplaza) los roles de un usuario.
 */
public interface AssignRolesUseCase {
    User execute(AssignRolesCommand command);
}
