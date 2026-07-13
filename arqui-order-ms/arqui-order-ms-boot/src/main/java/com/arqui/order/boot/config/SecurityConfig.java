package com.arqui.order.boot.config;

import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;

import java.time.Instant;

/**
 * Resource server JWT contra el JWKS de user-ms (defensa en profundidad: el gateway valida
 * en el edge y este micro re-valida). El decoder descarga el JWKS de forma lazy y lo cachea:
 * order-ms arranca aunque user-ms esté caído.
 *
 * Superficies del contrato openapi.yaml (diseño §5):
 * - /api/cart/**, /api/orders/**            → ROLE_USER
 * - /api/stock/**, /api/coupons/**, /api/admin/** → ROLE_ADMIN
 * - /api/payments/bank-callback             → permitAll (sin JWT; el HMAC lo verifica el adapter)
 * - actuator / swagger                       → permitAll
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        return http
                .csrf(csrf -> csrf.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/actuator/**").permitAll()
                        .requestMatchers("/swagger-ui/**", "/swagger-ui.html", "/v3/api-docs/**", "/webjars/**")
                        .permitAll()
                        // El banco no lleva JWT: la ruta es pública en la cadena de seguridad,
                        // pero el adapter verifica el HMAC-SHA256 antes de tocar nada (diseño §5).
                        .requestMatchers(HttpMethod.POST, "/api/payments/bank-callback").permitAll()
                        .requestMatchers("/api/stock/**", "/api/coupons/**", "/api/admin/**").hasRole("ADMIN")
                        .requestMatchers("/api/cart/**", "/api/orders/**").hasRole("USER")
                        .anyRequest().authenticated())
                .oauth2ResourceServer(oauth2 -> oauth2
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(jwtAuthenticationConverter()))
                        .authenticationEntryPoint(unauthorizedEntryPoint()))
                .exceptionHandling(exceptions -> exceptions.accessDeniedHandler(forbiddenHandler()))
                .build();
    }

    /** El claim `roles` de user-ms ya trae el prefijo ROLE_; no se añade otro. */
    private JwtAuthenticationConverter jwtAuthenticationConverter() {
        JwtGrantedAuthoritiesConverter authoritiesConverter = new JwtGrantedAuthoritiesConverter();
        authoritiesConverter.setAuthoritiesClaimName("roles");
        authoritiesConverter.setAuthorityPrefix("");
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(authoritiesConverter);
        return converter;
    }

    private AuthenticationEntryPoint unauthorizedEntryPoint() {
        return (request, response, exception) ->
                writeError(response, HttpServletResponse.SC_UNAUTHORIZED, "UNAUTHORIZED",
                        "Token JWT ausente, inválido o expirado");
    }

    private AccessDeniedHandler forbiddenHandler() {
        return (request, response, exception) ->
                writeError(response, HttpServletResponse.SC_FORBIDDEN, "FORBIDDEN",
                        "El token no tiene el rol requerido");
    }

    private static void writeError(HttpServletResponse response, int status, String code, String message)
            throws java.io.IOException {
        response.setStatus(status);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        response.getWriter().write("""
                {"status":%d,"code":"%s","message":"%s","timestamp":"%s"}"""
                .formatted(status, code, message, Instant.now()));
    }
}
