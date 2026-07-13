package com.arqui.billing.boot.config;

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
 * Resource server JWT contra el JWKS de user-ms (defensa en profundidad: el gateway ya
 * valida en el edge y este micro re-valida). El decoder descarga el JWKS en la primera
 * validación (lazy) y lo cachea: billing-ms arranca aunque user-ms esté caído.
 *
 * SIN rutas públicas de negocio (design.md §6): toda /api/invoices/** exige JWT.
 * Dos niveles de autorización: el listado del CMS (GET /api/invoices exacto) exige
 * ROLE_ADMIN AQUÍ, en la chain — no con @PreAuthorize: method security proxifica el
 * controller (implementa la interfaz generada) y los @RequestMapping del interface se
 * pierden con el JDK proxy. La visibilidad por factura (dueño = sub del JWT == user_id
 * → 404 si ajeno) la deciden las queries, que sí conocen la factura.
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
                        // listado del CMS: solo gestor (design.md §6); el resto de rutas
                        // (by-order, detalle, pdf) filtran por dueño en el use case
                        .requestMatchers(HttpMethod.GET, "/api/invoices").hasRole("ADMIN")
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

    /** 401 con el DTO común de error del contrato (status + code + message + timestamp). */
    private AuthenticationEntryPoint unauthorizedEntryPoint() {
        return (request, response, exception) ->
                writeError(response, HttpServletResponse.SC_UNAUTHORIZED, "UNAUTHORIZED",
                        "Token JWT ausente, inválido o expirado");
    }

    /** 403 con el DTO común de error del contrato. */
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
