package es.ugarrio.arqui.platform.security;

import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Identidad de la petición, derivada SIEMPRE del JWT validado (nunca de cabeceras:
 * x-user-id es falsificable si se accede al micro sin pasar por el gateway).
 * Claims reales de user-ms: sub = userId (UUID), email, roles (con prefijo ROLE_).
 * El token no lleva nombre: quien lo necesite, que consulte user-ms con el userId.
 */
public record CurrentUser(UUID userId, String email, Set<String> roles) {

    public static CurrentUser from(Jwt jwt) {
        List<String> roles = jwt.getClaimAsStringList("roles");
        return new CurrentUser(
                UUID.fromString(jwt.getSubject()),
                jwt.getClaimAsString("email"),
                roles == null ? Set.of() : Set.copyOf(roles));
    }

    /**
     * Para controllers que implementan interfaces generadas (OpenAPI interfaceOnly) y no
     * pueden declarar CurrentUser como parámetro: resuelve la identidad desde el
     * SecurityContext. En controllers propios, preferir la inyección como parámetro
     * (CurrentUserArgumentResolver).
     */
    public static CurrentUser fromContext() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth instanceof JwtAuthenticationToken jwtAuth) {
            return from(jwtAuth.getToken());
        }
        throw new AuthenticationCredentialsNotFoundException(
                "CurrentUser requiere una peticion autenticada con JWT");
    }

    public boolean isAdmin() {
        return roles.contains("ROLE_ADMIN");
    }
}
