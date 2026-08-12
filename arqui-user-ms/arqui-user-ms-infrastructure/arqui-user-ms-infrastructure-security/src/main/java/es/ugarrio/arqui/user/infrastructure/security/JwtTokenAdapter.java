package es.ugarrio.arqui.user.infrastructure.security;

import es.ugarrio.arqui.user.application.port.out.security.TokenGenerator;
import es.ugarrio.arqui.user.domain.model.User;
import io.jsonwebtoken.Jwts;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import java.util.Date;
import java.util.List;
import java.util.Objects;

@Component
public class JwtTokenAdapter implements TokenGenerator {
    private static final String ROLES_CLAIM = "roles";
    private static final String ROLE_PREFIX = "ROLE_";
    private final RsaKeyProvider keyProvider;
    private final long expirationMs;

    public JwtTokenAdapter(RsaKeyProvider keyProvider,
                           @Value("${jwt.expiration-ms:86400000}") long expirationMs) {
        this.keyProvider = keyProvider;
        this.expirationMs = expirationMs;
    }

    @Override
    public String generate(User user) {
        Date now = new Date();
        List<String> roles = user.roles().stream().map(r -> r.name()).filter(Objects::nonNull)
                .map(String::trim).filter(r -> !r.isEmpty()).map(JwtTokenAdapter::normalizeRole).distinct().toList();
        return Jwts.builder().header().keyId(keyProvider.keyId()).and()
                .subject(user.id().value().toString())
                .claim("email", user.email().value()).claim(ROLES_CLAIM, roles)
                .issuedAt(now).expiration(new Date(now.getTime() + expirationMs))
                .signWith(keyProvider.privateKey(), Jwts.SIG.RS256).compact();
    }

    public String generateFromClaims(String subject, String email, List<String> roles) {
        Date now = new Date();
        return Jwts.builder().header().keyId(keyProvider.keyId()).and()
                .subject(subject).claim("email", email).claim(ROLES_CLAIM, roles)
                .issuedAt(now).expiration(new Date(now.getTime() + expirationMs))
                .signWith(keyProvider.privateKey(), Jwts.SIG.RS256).compact();
    }

    static String normalizeRole(String role) {
        return role.startsWith(ROLE_PREFIX) ? role : ROLE_PREFIX + role;
    }
}
