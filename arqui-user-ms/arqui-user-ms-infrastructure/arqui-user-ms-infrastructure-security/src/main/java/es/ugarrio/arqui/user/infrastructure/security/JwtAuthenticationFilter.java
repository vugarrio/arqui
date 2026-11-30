package es.ugarrio.arqui.user.infrastructure.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.lang.NonNull;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import java.io.IOException;
import java.security.interfaces.RSAPublicKey;
import java.util.List;
import java.util.Objects;

@Component
@Slf4j
public class JwtAuthenticationFilter extends OncePerRequestFilter {
    private static final String AUTHORIZATION_HEADER = "Authorization";
    private static final String BEARER_PREFIX = "Bearer ";
    private static final String ROLES_CLAIM = "roles";
    private static final String ROLE_PREFIX = "ROLE_";
    private final RSAPublicKey verificationKey;

    public JwtAuthenticationFilter(RsaKeyProvider keyProvider) {
        this.verificationKey = keyProvider.publicKey();
        log.debug("JwtAuthenticationFilter initialized");
    }

    @Override
    protected void doFilterInternal(@NonNull HttpServletRequest request,
            @NonNull HttpServletResponse response, @NonNull FilterChain filterChain)
            throws ServletException, IOException {
        String header = request.getHeader(AUTHORIZATION_HEADER);
        if (header == null || !header.startsWith(BEARER_PREFIX)) {
            filterChain.doFilter(request, response);
            return;
        }
        try {
            Claims claims = Jwts.parser().verifyWith(verificationKey).build()
                    .parseSignedClaims(header.substring(BEARER_PREFIX.length())).getPayload();
            List<?> rawRoles = claims.get(ROLES_CLAIM, List.class);
            List<SimpleGrantedAuthority> authorities = rawRoles == null ? List.of()
                    : rawRoles.stream().filter(Objects::nonNull).map(Object::toString).map(String::trim)
                            .filter(r -> !r.isEmpty()).map(r -> r.startsWith(ROLE_PREFIX) ? r : ROLE_PREFIX + r)
                            .distinct().map(SimpleGrantedAuthority::new).toList();
            if (SecurityContextHolder.getContext().getAuthentication() == null)
                SecurityContextHolder.getContext().setAuthentication(
                        new UsernamePasswordAuthenticationToken(claims.getSubject(), null, authorities));
        } catch (Exception e) {
            SecurityContextHolder.clearContext();
            log.warn("Invalid JWT for {}: {}", request.getRequestURI(), e.getMessage());
        }
        filterChain.doFilter(request, response);
    }
}
