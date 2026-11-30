package es.ugarrio.arqui.platform.security;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class CurrentUserTest {

    @AfterEach
    void limpiarContexto() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void seConstruyeDesdeLosClaimsDelJwt() {
        Jwt jwt = jwtConSubEmailYRoles("11111111-1111-1111-1111-111111111111",
                "ana@example.com", List.of("ROLE_USER", "ROLE_ADMIN"));

        CurrentUser user = CurrentUser.from(jwt);

        assertThat(user.userId()).isEqualTo(UUID.fromString("11111111-1111-1111-1111-111111111111"));
        assertThat(user.email()).isEqualTo("ana@example.com");
        assertThat(user.roles()).containsExactlyInAnyOrder("ROLE_USER", "ROLE_ADMIN");
        assertThat(user.isAdmin()).isTrue();
    }

    @Test
    void sinRolesQuedaConjuntoVacio() {
        Jwt jwt = Jwt.withTokenValue("t")
                .header("alg", "RS256")
                .subject("22222222-2222-2222-2222-222222222222")
                .claim("email", "user@example.com")
                .build();

        CurrentUser user = CurrentUser.from(jwt);

        assertThat(user.roles()).isEmpty();
        assertThat(user.isAdmin()).isFalse();
    }

    @Test
    void soloRoleUserNoEsAdmin() {
        Jwt jwt = jwtConSubEmailYRoles("33333333-3333-3333-3333-333333333333",
                "user@example.com", List.of("ROLE_USER"));

        assertThat(CurrentUser.from(jwt).isAdmin()).isFalse();
    }

    @Test
    void subQueNoEsUuidLanza() {
        Jwt jwt = jwtConSubEmailYRoles("no-soy-un-uuid", "x@example.com", List.of("ROLE_USER"));

        assertThatIllegalArgumentException().isThrownBy(() -> CurrentUser.from(jwt));
    }

    @Test
    void fromContextResuelveLaIdentidadDelJwtAutenticado() {
        Jwt jwt = jwtConSubEmailYRoles("11111111-1111-1111-1111-111111111111",
                "ana@example.com", List.of("ROLE_USER"));
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt));

        CurrentUser user = CurrentUser.fromContext();

        assertThat(user.userId()).isEqualTo(UUID.fromString("11111111-1111-1111-1111-111111111111"));
        assertThat(user.email()).isEqualTo("ana@example.com");
    }

    @Test
    void fromContextSinAutenticacionJwtLanza() {
        assertThatExceptionOfType(AuthenticationCredentialsNotFoundException.class)
                .isThrownBy(CurrentUser::fromContext);
    }

    private Jwt jwtConSubEmailYRoles(String sub, String email, List<String> roles) {
        return Jwt.withTokenValue("t")
                .header("alg", "RS256")
                .subject(sub)
                .claim("email", email)
                .claim("roles", roles)
                .build();
    }
}
