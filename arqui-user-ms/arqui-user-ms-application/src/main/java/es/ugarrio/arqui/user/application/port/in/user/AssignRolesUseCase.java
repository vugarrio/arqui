package es.ugarrio.arqui.user.application.port.in.user;

import es.ugarrio.arqui.user.application.user.command.AssignRolesCommand;
import es.ugarrio.arqui.user.domain.model.User;

/**
 * Puerto de entrada: asigna (reemplaza) los roles de un usuario.
 */
public interface AssignRolesUseCase {
    User execute(AssignRolesCommand command);
}
