package com.arqui.order.infrastructure.rest;

import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;

import java.util.UUID;

/**
 * Resuelve el userId del cliente desde el JWT validado (claim `sub`, UUID). El cliente NUNCA
 * envía su cartId/userId: se toma del token (diseño §5). Defensa en profundidad: aunque el
 * gateway ya validó, el micro re-valida y es aquí donde se materializa la identidad.
 */
public final class AuthenticatedUser {

    private AuthenticatedUser() {
    }

    public static UUID currentUserId() {
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.getPrincipal() instanceof Jwt jwt) {
            return UUID.fromString(jwt.getSubject());
        }
        throw new IllegalStateException("No hay usuario autenticado en el contexto de seguridad");
    }
}
