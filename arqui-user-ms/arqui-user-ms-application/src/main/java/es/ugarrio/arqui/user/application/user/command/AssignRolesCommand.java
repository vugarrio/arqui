package es.ugarrio.arqui.user.application.user.command;

import java.util.Set;

/**
 * Comando para asignar (reemplazar) los roles de un usuario.
 * Se identifican los roles por nombre (ROLE_ADMIN, ROLE_USER...).
 */
public record AssignRolesCommand(
        String userId,
        Set<String> roleNames
) {}
