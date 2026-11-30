package es.ugarrio.arqui.platform.security;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.web.SecurityFilterChain;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class ArquiSecurityAutoConfigurationTest {

    /**
     * El JwtDecoder real exigiría spring.security.oauth2.resourceserver.jwt.jwk-set-uri
     * (y descargaría el JWKS): se aporta mockeado como bean de usuario para que el chain
     * del starter pueda construirse en el runner.
     */
    private WebApplicationContextRunner contextRunner() {
        return new WebApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(ArquiSecurityAutoConfiguration.class))
                .withUserConfiguration(MockJwtDecoder.class);
    }

    @Test
    void exponeElConverterDeRolesYElChainPorDefecto() {
        contextRunner().run(ctx -> {
            assertThat(ctx).hasSingleBean(JwtAuthenticationConverter.class);
            assertThat(ctx).hasSingleBean(SecurityFilterChain.class);
        });
    }

    @Test
    void unChainPropioRetiraElDelStarter() {
        contextRunner().withUserConfiguration(ChainPropio.class).run(ctx -> {
            assertThat(ctx).hasSingleBean(SecurityFilterChain.class);
            assertThat(ctx.getBean(SecurityFilterChain.class))
                    .isSameAs(ctx.getBean(ChainPropio.class).chain);
        });
    }

    @Test
    void unConverterPropioRetiraElDelStarter() {
        contextRunner().withUserConfiguration(ConverterPropio.class).run(ctx -> {
            assertThat(ctx).hasSingleBean(JwtAuthenticationConverter.class);
            assertThat(ctx.getBean(JwtAuthenticationConverter.class))
                    .isSameAs(ConverterPropio.INSTANCE);
        });
    }

    @Test
    void elConverterLeeElClaimRolesSinPrefijo() {
        contextRunner().run(ctx -> {
            JwtAuthenticationConverter converter = ctx.getBean(JwtAuthenticationConverter.class);
            Jwt jwt = Jwt.withTokenValue("t")
                    .header("alg", "RS256")
                    .subject("11111111-1111-1111-1111-111111111111")
                    .claim("roles", List.of("ROLE_ADMIN"))
                    .build();

            AbstractAuthenticationToken auth = converter.convert(jwt);

            // Spring Security 7 añade FACTOR_BEARER por su cuenta (soporte MFA);
            // lo que garantiza el starter es el claim roles tal cual, sin prefijo extra.
            assertThat(auth.getAuthorities())
                    .extracting(GrantedAuthority::getAuthority)
                    .contains("ROLE_ADMIN")
                    .doesNotContain("SCOPE_ROLE_ADMIN", "ROLE_ROLE_ADMIN");
        });
    }

    @Configuration(proxyBeanMethods = false)
    static class MockJwtDecoder {
        @Bean
        JwtDecoder jwtDecoder() {
            return mock(JwtDecoder.class);
        }
    }

    @Configuration(proxyBeanMethods = false)
    static class ChainPropio {
        SecurityFilterChain chain;

        @Bean
        SecurityFilterChain miChain(HttpSecurity http) throws Exception {
            chain = http.securityMatcher("/propio/**").build();
            return chain;
        }
    }

    @Configuration(proxyBeanMethods = false)
    static class ConverterPropio {
        static final JwtAuthenticationConverter INSTANCE = new JwtAuthenticationConverter();

        @Bean
        JwtAuthenticationConverter miConverter() {
            return INSTANCE;
        }
    }
}
