package es.ugarrio.arqui.platform.security;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.MethodParameter;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import java.lang.reflect.Method;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

class CurrentUserArgumentResolverTest {

    private final CurrentUserArgumentResolver resolver = new CurrentUserArgumentResolver();

    @AfterEach
    void limpiarContexto() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void soportaSoloParametrosDeTipoCurrentUser() {
        assertThat(resolver.supportsParameter(parametro("conCurrentUser", 0))).isTrue();
        assertThat(resolver.supportsParameter(parametro("conString", 0))).isFalse();
    }

    @Test
    void resuelveElCurrentUserDesdeElJwtDelContexto() {
        Jwt jwt = Jwt.withTokenValue("t")
                .header("alg", "RS256")
                .subject("11111111-1111-1111-1111-111111111111")
                .claim("email", "ana@example.com")
                .claim("roles", List.of("ROLE_USER"))
                .build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt));

        Object resuelto = resolver.resolveArgument(parametro("conCurrentUser", 0), null, null, null);

        assertThat(resuelto).isInstanceOf(CurrentUser.class);
        CurrentUser user = (CurrentUser) resuelto;
        assertThat(user.userId()).isEqualTo(UUID.fromString("11111111-1111-1111-1111-111111111111"));
        assertThat(user.email()).isEqualTo("ana@example.com");
    }

    @Test
    void sinAutenticacionJwtLanzaEnVezDeNpe() {
        assertThatExceptionOfType(AuthenticationCredentialsNotFoundException.class)
                .isThrownBy(() -> resolver.resolveArgument(parametro("conCurrentUser", 0), null, null, null));
    }

    @Test
    void conAutenticacionQueNoEsJwtTambienLanza() {
        SecurityContextHolder.getContext()
                .setAuthentication(new TestingAuthenticationToken("user", "pass"));

        assertThatExceptionOfType(AuthenticationCredentialsNotFoundException.class)
                .isThrownBy(() -> resolver.resolveArgument(parametro("conCurrentUser", 0), null, null, null));
    }

    @SuppressWarnings("unused")
    private void conCurrentUser(CurrentUser user) { }

    @SuppressWarnings("unused")
    private void conString(String otro) { }

    private MethodParameter parametro(String metodo, int indice) {
        try {
            Method m = metodo.equals("conCurrentUser")
                    ? getClass().getDeclaredMethod("conCurrentUser", CurrentUser.class)
                    : getClass().getDeclaredMethod("conString", String.class);
            return new MethodParameter(m, indice);
        } catch (NoSuchMethodException e) {
            throw new IllegalStateException(e);
        }
    }
}
