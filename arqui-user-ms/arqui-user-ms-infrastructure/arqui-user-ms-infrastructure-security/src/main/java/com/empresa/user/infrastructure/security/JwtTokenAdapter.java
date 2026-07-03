package com.empresa.user.infrastructure.security;

import com.empresa.user.application.port.out.security.TokenGenerator;
import com.empresa.user.domain.model.User;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.List;
import java.util.Objects;

@Component
public class JwtTokenAdapter implements TokenGenerator {
    private static final String ROLES_CLAIM = "roles";
    private static final String ROLE_PREFIX = "ROLE_";
    private final SecretKey signingKey;
    private final long expirationMs;

    public JwtTokenAdapter(@Value("${jwt.secret}") String secret,
                           @Value("${jwt.expiration-ms:86400000}") long expirationMs) {
        this.signingKey = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.expirationMs = expirationMs;
    }

    @Override
    public String generate(User user) {
        Date now = new Date();
        List<String> roles = user.roles().stream().map(r -> r.name()).filter(Objects::nonNull)
                .map(String::trim).filter(r -> !r.isEmpty()).map(JwtTokenAdapter::normalizeRole).distinct().toList();
        return Jwts.builder().subject(user.id().value().toString())
                .claim("email", user.email().value()).claim(ROLES_CLAIM, roles)
                .issuedAt(now).expiration(new Date(now.getTime() + expirationMs)).signWith(signingKey).compact();
    }

    public String generateFromClaims(String subject, String email, List<String> roles) {
        Date now = new Date();
        return Jwts.builder().subject(subject).claim("email", email).claim(ROLES_CLAIM, roles)
                .issuedAt(now).expiration(new Date(now.getTime() + expirationMs)).signWith(signingKey).compact();
    }

    public SecretKey signingKey() { return signingKey; }

    static String normalizeRole(String role) {
        return role.startsWith(ROLE_PREFIX) ? role : ROLE_PREFIX + role;
    }
}
